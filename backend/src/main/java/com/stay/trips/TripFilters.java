package com.stay.trips;

import java.math.BigDecimal;

/**
 * Filters as shown to clients. The budget bounds are per person per night; {@code currency} is the currency of the
 * budget and of all deck prices.
 */
public record TripFilters(BigDecimal minPricePerPerson, BigDecimal maxPricePerPerson, Integer minStars, String sort,
                          String currency) {

    public static TripFilters of(Trip trip, String currency) {
        return new TripFilters(trip.getFilterMinPricePerPerson(), trip.getFilterMaxPricePerPerson(),
                trip.getFilterMinStars(), trip.getFilterSort(), currency);
    }

    public boolean active() {
        return minPricePerPerson != null || maxPricePerPerson != null || minStars != null || !"RECOMMENDED".equals(sort);
    }
}
