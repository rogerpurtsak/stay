package com.stay.provider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Everything a provider needs to find and price stays for a trip.
 * MVP occupancy: all guests are adults sharing one room/unit.
 * Coordinates are nullable only so mock mode can serve legacy trips.
 */
public record TripSearchCriteria(
        BigDecimal latitude,
        BigDecimal longitude,
        int radiusMeters,
        LocalDate checkin,
        LocalDate checkout,
        int adults,
        String currency,
        String guestNationality,
        int limit,
        String vibe) {

    public int nights() {
        return (int) ChronoUnit.DAYS.between(checkin, checkout);
    }

    /** Identity of a search for caching/coalescing. Excludes vibe: providers other than mock ignore it. */
    public String fingerprint(StaySource source) {
        return String.join("|", source.name(),
                String.valueOf(latitude), String.valueOf(longitude), String.valueOf(radiusMeters),
                checkin.toString(), checkout.toString(), String.valueOf(adults),
                currency, guestNationality, String.valueOf(limit),
                source == StaySource.MOCK && vibe != null ? vibe : "");
    }
}
