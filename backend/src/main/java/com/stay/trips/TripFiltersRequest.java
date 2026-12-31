package com.stay.trips;

import java.math.BigDecimal;

/**
 * The trip's shared deck filters; any member may set them. The whole set is replaced: null clears a filter.
 * {@code sort} is RECOMMENDED (default) or PRICE_ASC ("cheapest first").
 */
public record TripFiltersRequest(BigDecimal maxPricePerNight, Integer minStars, String sort) {
}
