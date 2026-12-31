package com.stay.trips;

import com.stay.provider.ProviderMode;
import com.stay.provider.StayProviderProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

/**
 * Trip creation rules. Failures are IllegalArgumentException (HTTP 400).
 * MVP occupancy: guests = adults in one room, so guests is bounded by what one room can sensibly hold.
 */
@Component
public class TripValidator {

    public static final int MAX_GUESTS = 10;
    public static final int MAX_RADIUS_KM = 200;
    public static final int MAX_STAY_NIGHTS = 90;

    private static final BigDecimal LAT_MAX = BigDecimal.valueOf(90);
    private static final BigDecimal LON_MAX = BigDecimal.valueOf(180);

    private final StayProviderProperties providerProps;
    private final Clock clock;

    public TripValidator(StayProviderProperties providerProps, Clock clock) {
        this.providerProps = providerProps;
        this.clock = clock;
    }

    public void validate(CreateTripRequest r) {
        if (r.locationName() == null || r.locationName().isBlank()) {
            throw new IllegalArgumentException("locationName is required");
        }
        if (r.radiusKm() < 1) {
            throw new IllegalArgumentException("radiusKm must be at least 1");
        }
        if (r.guests() < 1) {
            throw new IllegalArgumentException("guests must be at least 1");
        }
        boolean hasLat = r.latitude() != null;
        boolean hasLon = r.longitude() != null;
        if (hasLat != hasLon) {
            throw new IllegalArgumentException("latitude and longitude must be provided together");
        }
        if (hasLat) {
            if (r.latitude().abs().compareTo(LAT_MAX) > 0) {
                throw new IllegalArgumentException("latitude must be between -90 and 90");
            }
            if (r.longitude().abs().compareTo(LON_MAX) > 0) {
                throw new IllegalArgumentException("longitude must be between -180 and 180");
            }
        } else if (providerProps.mode() != ProviderMode.MOCK) {
            throw new IllegalArgumentException("A destination with map coordinates is required. Pick a place from the search results.");
        }
        if (r.radiusKm() > MAX_RADIUS_KM) {
            throw new IllegalArgumentException("radiusKm must be at most " + MAX_RADIUS_KM);
        }
        if (r.guests() > MAX_GUESTS) {
            throw new IllegalArgumentException("guests must be at most " + MAX_GUESTS + " (one room)");
        }
        // One day of slack so a user whose local date is ahead of UTC can still book "today".
        LocalDate earliest = LocalDate.now(clock).minusDays(1);
        if (r.startDate().isBefore(earliest)) {
            throw new IllegalArgumentException("startDate must not be in the past");
        }
        if (!r.endDate().isAfter(r.startDate())) {
            throw new IllegalArgumentException("endDate must be after startDate");
        }
        if (r.startDate().plusDays(MAX_STAY_NIGHTS).isBefore(r.endDate())) {
            throw new IllegalArgumentException("A trip can be at most " + MAX_STAY_NIGHTS + " nights");
        }
    }
}
