package com.stay.trips;

import java.math.BigDecimal;

/** Filters as shown to clients. {@code currency} is the currency of the budget and of all deck prices. */
public record TripFilters(BigDecimal maxPricePerNight, Integer minStars, String sort, String currency) {

    public static TripFilters of(Trip trip, String currency) {
        return new TripFilters(trip.getFilterMaxPricePerNight(), trip.getFilterMinStars(), trip.getFilterSort(), currency);
    }

    public boolean active() {
        return maxPricePerNight != null || minStars != null || !"RECOMMENDED".equals(sort);
    }
}
