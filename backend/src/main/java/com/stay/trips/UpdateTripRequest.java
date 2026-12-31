package com.stay.trips;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Owner's edit of a trip (issue #57). Every field is optional: null means "unchanged".
 * A new destination is given as {@code locationName} together with its coordinates (required in sandbox mode),
 * exactly as at creation; dates are given as a pair or one at a time.
 */
public record UpdateTripRequest(
        String locationName,
        BigDecimal latitude,
        BigDecimal longitude,
        Integer radiusKm,
        Integer guests,
        LocalDate startDate,
        LocalDate endDate) {
}
