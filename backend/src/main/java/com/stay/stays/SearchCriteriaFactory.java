package com.stay.stays;

import com.stay.common.StayApiException;
import com.stay.provider.ProviderMode;
import com.stay.provider.StayProviderProperties;
import com.stay.provider.TripSearchCriteria;
import com.stay.provider.liteapi.LiteApiProperties;
import com.stay.trips.Trip;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Builds the provider search from a trip. MVP occupancy: all guests are adults in one room. */
@Component
public class SearchCriteriaFactory {

    private static final int MAX_RADIUS_KM = 200;

    private final StayProviderProperties providerProps;
    private final LiteApiProperties liteApi;

    public SearchCriteriaFactory(StayProviderProperties providerProps, LiteApiProperties liteApi) {
        this.providerProps = providerProps;
        this.liteApi = liteApi;
    }

    public TripSearchCriteria forTrip(Trip trip) {
        boolean mock = providerProps.mode() == ProviderMode.MOCK;
        if (!mock && (trip.getLatitude() == null || trip.getLongitude() == null)) {
            throw new StayApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TRIP_LOCATION_MISSING",
                    "This trip has no map location. Create a new trip and pick a destination from the search.");
        }
        if (trip.getEndDate() == null || trip.getStartDate() == null || !trip.getEndDate().isAfter(trip.getStartDate())) {
            throw new StayApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TRIP_INVALID", "Trip dates are invalid");
        }
        int radiusKm = Math.max(1, Math.min(trip.getRadiusKm(), MAX_RADIUS_KM));
        return new TripSearchCriteria(
                trip.getLatitude(), trip.getLongitude(),
                Math.multiplyExact(radiusKm, 1000),
                trip.getStartDate(), trip.getEndDate(),
                Math.max(1, trip.getGuests()),
                liteApi.currency().toUpperCase(java.util.Locale.ROOT),
                liteApi.guestNationality().toUpperCase(java.util.Locale.ROOT),
                liteApi.searchLimit(),
                trip.getVibe());
    }

    /** Display currency for prices and the trip budget filter. */
    public String currency() {
        return liteApi.currency().toUpperCase(java.util.Locale.ROOT);
    }

    /** Same as {@link #forTrip} but null instead of throwing (for read paths that must not fail on legacy trips). */
    public TripSearchCriteria forTripOrNull(Trip trip) {
        try {
            return forTrip(trip);
        } catch (StayApiException e) {
            return null;
        }
    }
}
