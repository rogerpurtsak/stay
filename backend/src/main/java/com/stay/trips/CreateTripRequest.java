package com.stay.trips;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;

/** latitude/longitude come from the destination picker; both or neither. Validated in {@link TripValidator}. */
public record CreateTripRequest(
        @NotBlank String locationName,
        BigDecimal latitude,
        BigDecimal longitude,
        @Positive int radiusKm,
        @Positive int guests,
        @NotBlank String vibe,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate) {
}
