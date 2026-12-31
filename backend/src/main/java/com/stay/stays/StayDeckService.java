package com.stay.stays;

import com.stay.common.ResourceNotFoundException;
import com.stay.common.StayApiException;
import com.stay.provider.ProviderException;
import com.stay.provider.ProviderProperty;
import com.stay.provider.StaySource;
import com.stay.provider.TripSearchCriteria;
import com.stay.stays.StayResponse.QuoteStatus;
import com.stay.swipes.Swipe;
import com.stay.swipes.SwipeRepository;
import com.stay.trips.Trip;
import com.stay.trips.TripAccessService;
import com.stay.users.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Trip-scoped discovery: shared candidate deck, per-member filtering, refresh and detail.
 * Deliberately not @Transactional: provider HTTP calls must never run inside a DB transaction.
 */
@Service
public class StayDeckService {

    private static final Logger log = LoggerFactory.getLogger(StayDeckService.class);

    /**
     * Deck for one member plus the trip's total candidate count (to tell "all swiped" from "nothing found")
     * and how many unswiped cards the trip's filters are hiding (to tell "nothing left" from "nothing matches").
     */
    public record Deck(List<StayResponse> stays, int totalCandidates, int hiddenByFilters) {}

    private final TripAccessService access;
    private final SearchCriteriaFactory criteriaFactory;
    private final SearchCoordinator coordinator;
    private final CandidateStore store;
    private final StayViewService view;
    private final SwipeRepository swipeRepository;
    private final RoomContentCache roomCache;
    private final com.stay.trips.TripRepository tripRepository;
    private final int maxCandidates;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
    /** How many top-of-deck cards get their room photos/beds loaded together with the deck. */
    private static final int ENRICH_TOP = 3;

    public StayDeckService(TripAccessService access, SearchCriteriaFactory criteriaFactory,
                           SearchCoordinator coordinator, CandidateStore store, StayViewService view,
                           SwipeRepository swipeRepository, RoomContentCache roomCache,
                           com.stay.trips.TripRepository tripRepository,
                           @Value("${stay.deck.max-candidates-per-trip:120}") int maxCandidates) {
        this.access = access;
        this.criteriaFactory = criteriaFactory;
        this.coordinator = coordinator;
        this.store = store;
        this.view = view;
        this.swipeRepository = swipeRepository;
        this.roomCache = roomCache;
        this.tripRepository = tripRepository;
        this.maxCandidates = maxCandidates;
    }

    public Deck deck(User user, UUID tripId) {
        Trip trip = access.requireMember(tripId, user);
        List<UUID> candidates = store.candidateIds(tripId);
        // first load, or the trip was edited since the deck was last searched (e.g. a wider radius)
        if (candidates.isEmpty() || trip.getDeckSearchedVersion() < trip.getDeckVersion()) {
            Searched s = searchAndPersist(trip, false);
            return buildDeck(s.trip(), user, s.candidates());
        }
        return buildDeck(trip, user, candidates);
    }

    /** Per-person nightly prices behind the budget slider: currency, party size and one price per priced stay. */
    public record PriceList(String currency, int guests, List<BigDecimal> prices) {}

    /**
     * The current per-person nightly price of every bookable property in the trip's deck, ascending, ignoring the
     * filters and anyone's swipes, so the slider shows the same range to every member. Searches first if needed.
     */
    public PriceList prices(User user, UUID tripId) {
        Trip trip = access.requireMember(tripId, user);
        List<UUID> candidates = store.candidateIds(tripId);
        boolean searched = false;
        if (candidates.isEmpty() || trip.getDeckSearchedVersion() < trip.getDeckVersion()) {
            Searched s = searchAndPersist(trip, false);
            trip = s.trip();
            candidates = s.candidates();
            searched = true;
        }
        String currency = criteriaFactory.currency();
        List<BigDecimal> prices = perPersonPrices(trip, candidates, currency);
        if (prices.isEmpty() && !candidates.isEmpty() && !searched) {
            // every quote has expired (quotes are held in memory with a TTL): re-quote once, like the deck's refresh
            Searched s = searchAndPersist(trip, false);
            trip = s.trip();
            prices = perPersonPrices(trip, s.candidates(), currency);
        }
        return new PriceList(currency, trip.getGuests(), prices);
    }

    private List<BigDecimal> perPersonPrices(Trip trip, List<UUID> candidates, String currency) {
        return view.forIds(trip, candidates).stream()
                .map(s -> DeckFilters.perPerson(s, currency))
                .filter(java.util.Objects::nonNull)
                .sorted()
                .toList();
    }

    /** Explicit refresh: re-quotes, appends newly found properties, never drops or re-deals existing ones. */
    public Deck refresh(User user, UUID tripId) {
        Searched s = searchAndPersist(access.requireMember(tripId, user), true);
        return buildDeck(s.trip(), user, s.candidates());
    }

    public StayResponse detail(User user, UUID tripId, UUID stayId) {
        Trip trip = access.requireMember(tripId, user);
        // Plain SQL here on purpose: loading the entity first would leave a stale copy in the request's
        // (open-in-view) session after the details update below.
        CandidateStore.StayRef stay = store.findRef(stayId)
                .filter(s -> store.isCandidate(tripId, stayId) || hasSwipe(tripId, stayId))
                .orElseThrow(() -> new ResourceNotFoundException("Stay not found in this trip"));

        enrich(stayId, stay);
        return view.forIds(trip, List.of(stayId)).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Stay not found in this trip"));
    }

    private boolean hasSwipe(UUID tripId, UUID stayId) {
        return swipeRepository.existsByTripIdAndStayId(tripId, stayId);
    }

    /** The deck after a search, with the trip it was searched for (newer than the caller's if it was edited meanwhile). */
    private record Searched(Trip trip, List<UUID> candidates) {}

    private Searched searchAndPersist(Trip trip, boolean force) {
        Trip current = trip;
        try {
            boolean persisted = false;
            // at most one retry: the trip was edited while we were searching, so search again with the new criteria
            for (int attempt = 0; attempt < 2 && !persisted; attempt++) {
                TripSearchCriteria criteria = criteriaFactory.forTrip(current);
                SearchCoordinator.CachedSearch result = coordinator.search(criteria, force);
                persisted = store.persist(current.getId(), result.result(), maxCandidates, current.getDeckVersion());
                if (!persisted) current = reload(current);
            }
            if (!persisted) {
                throw new StayApiException(HttpStatus.SERVICE_UNAVAILABLE, "TRIP_CHANGED",
                        "The trip was changed while we were searching. Please try again.");
            }
        } catch (ProviderException e) {
            throw new StayApiException(e.getKind().status, e.getKind().code, e.getMessage()
                    + (e.getKind().retryable ? ". Please try again." : ""));
        }
        return new Searched(current, store.candidateIds(trip.getId()));
    }

    /** The trip as committed now, not the copy cached in this request's (open-in-view) persistence context. */
    private Trip reload(Trip stale) {
        if (entityManager.contains(stale)) entityManager.detach(stale);
        return tripRepository.findById(stale.getId()).filter(t -> !t.isDeleted())
                .orElseThrow(com.stay.trips.TripAccessService::deleted);
    }

    private Deck buildDeck(Trip trip, User user, List<UUID> candidates) {
        Set<UUID> swiped = swipeRepository.findByTripIdAndUserId(trip.getId(), user.getId()).stream()
                .map(Swipe::getStayId).collect(Collectors.toSet());
        List<UUID> remaining = candidates.stream().filter(id -> !swiped.contains(id)).toList();

        List<StayResponse> available = view.forIds(trip, remaining).stream()
                // a property that is sold out for these dates cannot be chosen; liked ones stay visible elsewhere
                .filter(s -> !QuoteStatus.UNAVAILABLE.name().equals(s.quoteStatus()))
                .toList();
        DeckFilters.Result filtered = DeckFilters.of(trip).apply(available, criteriaFactory.currency());

        // room photos/beds for the cards about to be seen, in the order they will be seen
        List<UUID> order = filtered.shown().stream().map(StayResponse::id).toList();
        boolean enriched = false;
        for (UUID id : order.subList(0, Math.min(ENRICH_TOP, order.size()))) {
            Optional<CandidateStore.StayRef> ref = store.findRef(id);
            if (ref.isPresent() && enrich(id, ref.get())) enriched = true;
        }
        List<StayResponse> cards = enriched ? view.forIds(trip, order) : filtered.shown();
        return new Deck(cards, candidates.size(), filtered.hidden());
    }

    /**
     * Lazily loads one property's full content: description, more photos (stored once) and its room types
     * (cached in memory) so the offered room can be shown with its own photos and beds. Bounded: only the
     * few cards being looked at, never one call per card in the deck. Failures keep the search-time content.
     */
    /** @return true if anything was loaded */
    private boolean enrich(UUID stayId, CandidateStore.StayRef stay) {
        if (StaySource.MOCK.name().equals(stay.source()) || !stay.source().equals(coordinator.source().name())) return false;
        boolean needContent = !stay.detailsFetched();
        boolean needRooms = roomCache.get(stay.source(), stay.externalId()).isEmpty();
        if (!needContent && !needRooms) return false;
        try {
            Optional<ProviderProperty> details = coordinator.fetchDetails(stay.externalId());
            details.ifPresent(d -> {
                roomCache.put(stay.source(), stay.externalId(), d.rooms());
                if (needContent) store.applyDetails(coordinator.source(), d);
            });
            return details.isPresent();
        } catch (ProviderException e) {
            log.warn("event=stay_details_failed stayId={} kind={}", stayId, e.getKind());
            return false;
        }
    }
}
