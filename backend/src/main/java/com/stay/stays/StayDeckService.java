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

import java.util.*;
import java.util.stream.Collectors;

/**
 * Trip-scoped discovery: shared candidate deck, per-member filtering, refresh and detail.
 * Deliberately not @Transactional: provider HTTP calls must never run inside a DB transaction.
 */
@Service
public class StayDeckService {

    private static final Logger log = LoggerFactory.getLogger(StayDeckService.class);

    /** Deck for one member plus the trip's total candidate count (to tell "all swiped" from "nothing found"). */
    public record Deck(List<StayResponse> stays, int totalCandidates) {}

    private final TripAccessService access;
    private final SearchCriteriaFactory criteriaFactory;
    private final SearchCoordinator coordinator;
    private final CandidateStore store;
    private final StayViewService view;
    private final SwipeRepository swipeRepository;
    private final RoomContentCache roomCache;
    private final int maxCandidates;
    /** How many top-of-deck cards get their room photos/beds loaded together with the deck. */
    private static final int ENRICH_TOP = 3;

    public StayDeckService(TripAccessService access, SearchCriteriaFactory criteriaFactory,
                           SearchCoordinator coordinator, CandidateStore store, StayViewService view,
                           SwipeRepository swipeRepository, RoomContentCache roomCache,
                           @Value("${stay.deck.max-candidates-per-trip:120}") int maxCandidates) {
        this.access = access;
        this.criteriaFactory = criteriaFactory;
        this.coordinator = coordinator;
        this.store = store;
        this.view = view;
        this.swipeRepository = swipeRepository;
        this.roomCache = roomCache;
        this.maxCandidates = maxCandidates;
    }

    public Deck deck(User user, UUID tripId) {
        Trip trip = access.requireMember(tripId, user);
        List<UUID> candidates = store.candidateIds(tripId);
        if (candidates.isEmpty()) {
            candidates = searchAndPersist(trip, false);
        }
        return buildDeck(trip, user, candidates);
    }

    /** Explicit refresh: re-quotes, appends newly found properties, never drops or re-deals existing ones. */
    public Deck refresh(User user, UUID tripId) {
        Trip trip = access.requireMember(tripId, user);
        return buildDeck(trip, user, searchAndPersist(trip, true));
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

    private List<UUID> searchAndPersist(Trip trip, boolean force) {
        TripSearchCriteria criteria = criteriaFactory.forTrip(trip);
        try {
            SearchCoordinator.CachedSearch result = coordinator.search(criteria, force);
            store.persist(trip.getId(), result.result(), maxCandidates);
        } catch (ProviderException e) {
            throw new StayApiException(e.getKind().status, e.getKind().code, e.getMessage()
                    + (e.getKind().retryable ? ". Please try again." : ""));
        }
        return store.candidateIds(trip.getId());
    }

    private Deck buildDeck(Trip trip, User user, List<UUID> candidates) {
        Set<UUID> swiped = swipeRepository.findByTripIdAndUserId(trip.getId(), user.getId()).stream()
                .map(Swipe::getStayId).collect(Collectors.toSet());
        List<UUID> remaining = candidates.stream().filter(id -> !swiped.contains(id)).toList();

        remaining.stream().limit(ENRICH_TOP).forEach(id -> store.findRef(id).ifPresent(ref -> enrich(id, ref)));

        List<StayResponse> cards = view.forIds(trip, remaining).stream()
                // a property that is sold out for these dates cannot be chosen; liked ones stay visible elsewhere
                .filter(s -> !QuoteStatus.UNAVAILABLE.name().equals(s.quoteStatus()))
                .toList();
        return new Deck(cards, candidates.size());
    }

    /**
     * Lazily loads one property's full content: description, more photos (stored once) and its room types
     * (cached in memory) so the offered room can be shown with its own photos and beds. Bounded: only the
     * few cards being looked at, never one call per card in the deck. Failures keep the search-time content.
     */
    private void enrich(UUID stayId, CandidateStore.StayRef stay) {
        if (StaySource.MOCK.name().equals(stay.source()) || !stay.source().equals(coordinator.source().name())) return;
        boolean needContent = !stay.detailsFetched();
        boolean needRooms = roomCache.get(stay.source(), stay.externalId()).isEmpty();
        if (!needContent && !needRooms) return;
        try {
            Optional<ProviderProperty> details = coordinator.fetchDetails(stay.externalId());
            details.ifPresent(d -> {
                roomCache.put(stay.source(), stay.externalId(), d.rooms());
                if (needContent) store.applyDetails(coordinator.source(), d);
            });
        } catch (ProviderException e) {
            log.warn("event=stay_details_failed stayId={} kind={}", stayId, e.getKind());
        }
    }
}
