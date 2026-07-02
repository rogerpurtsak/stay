package com.stay.trips;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;

public record CreateTripRequest(
        @NotBlank String locationName,
        @Positive int radiusKm,
        @Positive int guests,
        @NotBlank String vibe,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate) {
}
