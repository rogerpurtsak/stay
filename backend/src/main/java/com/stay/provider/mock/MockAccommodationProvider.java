package com.stay.provider.mock;

import com.stay.provider.*;
import com.stay.stays.Stay;
import com.stay.stays.StayRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;

/**
 * Offline provider backed by the seeded (fictional) stays. Deterministic: ordered by name, vibe filter only.
 * The seeds are global fictional listings, so no geographic filtering is applied (matches historical behaviour).
 */
public class MockAccommodationProvider implements AccommodationProvider {

    private final StayRepository stayRepository;
    private final Clock clock;

    public MockAccommodationProvider(StayRepository stayRepository, Clock clock) {
        this.stayRepository = stayRepository;
        this.clock = clock;
    }

    @Override
    public StaySource source() {
        return StaySource.MOCK;
    }

    @Override
    public SearchResult search(TripSearchCriteria c) {
        String vibe = c.vibe();
        boolean hasVibe = vibe != null && !vibe.isBlank() && !vibe.equals("Any");
        List<Stay> stays = hasVibe
                ? stayRepository.findBySourceAndVibe(StaySource.MOCK.name(), vibe)
                : stayRepository.findBySource(StaySource.MOCK.name());

        List<ProviderListing> listings = stays.stream()
                .sorted(Comparator.comparing(Stay::getName).thenComparing(s -> s.getId().toString()))
                .map(s -> new ProviderListing(toProperty(s), quote(s, c)))
                .toList();
        return new SearchResult(StaySource.MOCK, listings, clock.instant());
    }

    private static ProviderProperty toProperty(Stay s) {
        return new ProviderProperty(s.getExternalId(), s.getName(), s.getLocationName(), s.getAddress(),
                s.getLatitude(), s.getLongitude(), s.getDescription(), s.getRating(), s.getReviewCount(),
                s.getStarRating(), List.of());
    }

    private static ProviderQuote quote(Stay s, TripSearchCriteria c) {
        return quoteFor(s.getPriceFrom(), c.nights());
    }

    /** Deterministic mock quote: the seeded nightly price times the number of nights. */
    public static ProviderQuote quoteFor(BigDecimal seededNightly, int nights) {
        if (seededNightly == null) return null;
        int n = Math.max(1, nights);
        BigDecimal nightly = seededNightly.setScale(2, RoundingMode.HALF_UP);
        return new ProviderQuote(nightly.multiply(BigDecimal.valueOf(n)), "EUR", nightly, n,
                ProviderQuote.TaxStatus.UNKNOWN, null);
    }
}
