package com.stay.trips;

import java.math.BigDecimal;

/**
 * The trip's shared deck filters; any member may set them. The whole set is replaced: null clears a filter.
 * The budget is a range per person per night (whole-stay price / nights / guests) in the display currency;
 * either bound may be null. {@code sort} is RECOMMENDED (default) or PRICE_ASC ("cheapest first").
 */
public record TripFiltersRequest(BigDecimal minPricePerPerson, BigDecimal maxPricePerPerson, Integer minStars, String sort) {
}
