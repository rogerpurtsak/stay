package com.stay.stays;

import com.stay.provider.ProviderListing;
import com.stay.provider.ProviderQuote;
import com.stay.provider.ProviderRoom;
import com.stay.provider.StaySource;
import com.stay.provider.TripSearchCriteria;
import com.stay.provider.mock.MockAccommodationProvider;
import com.stay.stays.StayResponse.QuoteStatus;
import com.stay.stays.StayResponse.QuoteView;
import com.stay.trips.Trip;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Builds {@link StayResponse}s in the context of one trip: price/availability always come from that trip's
 * own (short-lived) quote and never from a global per-property field, so prices cannot leak across trips.
 */
@Service
public class StayViewService {

    private final StayRepository stayRepository;
    private final SearchCoordinator coordinator;
    private final SearchCriteriaFactory criteriaFactory;
    private final RoomContentCache rooms;

    public StayViewService(StayRepository stayRepository, SearchCoordinator coordinator,
                           SearchCriteriaFactory criteriaFactory, RoomContentCache rooms) {
        this.rooms = rooms;
        this.stayRepository = stayRepository;
        this.coordinator = coordinator;
        this.criteriaFactory = criteriaFactory;
    }

    /** Responses for the given stay ids, in the given order. Unknown ids are skipped. */
    @Transactional(readOnly = true)
    public List<StayResponse> forIds(Trip trip, List<UUID> ids) {
        if (ids.isEmpty()) return List.of();
        Map<UUID, Stay> byId = new HashMap<>();
        stayRepository.findAllByIdIn(ids).forEach(s -> byId.put(s.getId(), s));
        List<Stay> ordered = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
        return forStays(trip, ordered);
    }

    @Transactional(readOnly = true)
    public List<StayResponse> forStays(Trip trip, Collection<Stay> stays) {
        TripSearchCriteria criteria = criteriaFactory.forTripOrNull(trip);
        SearchCoordinator.CachedSearch cached = criteria == null ? null : coordinator.peek(criteria);
        int nights = (int) ChronoUnit.DAYS.between(trip.getStartDate(), trip.getEndDate());

        List<StayResponse> out = new ArrayList<>(stays.size());
        for (Stay s : stays) {
            QuoteView q = quote(s, nights, cached, criteria != null);
            // Only seeded demo data keeps its generic booking link; sandbox cards are never bookable.
            boolean bookable = StaySource.MOCK.name().equals(s.getSource());
            out.add(StayResponse.of(s, q, bookable, roomContent(s, q), trip.getGuests()));
        }
        return out;
    }

    /** The room this trip's offer is for, if its content is known (cached from a detail lookup). */
    private ProviderRoom roomContent(Stay s, QuoteView q) {
        if (q.status() != QuoteStatus.CURRENT || q.room() == null || q.room().roomId() == null) return null;
        return rooms.get(s.getSource(), s.getExternalId())
                .flatMap(list -> list.stream().filter(r -> r.id().equals(q.room().roomId())).findFirst())
                .orElse(null);
    }

    private QuoteView quote(Stay s, int nights, SearchCoordinator.CachedSearch cached, boolean searchable) {
        if (StaySource.MOCK.name().equals(s.getSource())) {
            ProviderQuote q = MockAccommodationProvider.quoteFor(s.getPriceFrom(), nights);
            return q == null
                    ? QuoteView.none(QuoteStatus.NONE, nights, null)
                    : new QuoteView(QuoteStatus.CURRENT, q.total(), q.nightly(), q.currency(), q.nights(),
                            null, q.taxStatus(), q.extraFees(), null);
        }
        if (!searchable || cached == null || !cached.result().source().name().equals(s.getSource())) {
            return QuoteView.none(QuoteStatus.EXPIRED, nights, null);
        }
        ProviderListing l = cached.byExternalId().get(s.getExternalId());
        if (l == null || l.quote() == null) {
            return QuoteView.none(QuoteStatus.UNAVAILABLE, nights, cached.result().fetchedAt());
        }
        ProviderQuote q = l.quote();
        return new QuoteView(QuoteStatus.CURRENT, q.total(), q.nightly(), q.currency(), q.nights(),
                cached.result().fetchedAt(), q.taxStatus(), q.extraFees(), q.room());
    }
}
