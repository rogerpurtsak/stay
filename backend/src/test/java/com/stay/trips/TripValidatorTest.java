package com.stay.trips;

import com.stay.provider.ProviderMode;
import com.stay.provider.StayProviderProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TripValidatorTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2027-01-10T12:00:00Z"), ZoneOffset.UTC);
    private final TripValidator sandbox = new TripValidator(new StayProviderProperties(ProviderMode.LITEAPI_SANDBOX), CLOCK);
    private final TripValidator mock = new TripValidator(new StayProviderProperties(ProviderMode.MOCK), CLOCK);

    private static CreateTripRequest req(Double lat, Double lon, int radius, int guests, String from, String to) {
        return new CreateTripRequest("Somewhere", lat == null ? null : BigDecimal.valueOf(lat),
                lon == null ? null : BigDecimal.valueOf(lon), radius, guests, "Any",
                java.time.LocalDate.parse(from), java.time.LocalDate.parse(to));
    }

    @Test
    void acceptsAValidTrip() {
        assertThatCode(() -> sandbox.validate(req(28.09, -16.73, 10, 4, "2027-03-13", "2027-03-19"))).doesNotThrowAnyException();
        assertThatCode(() -> sandbox.validate(req(-90.0, 180.0, 200, 10, "2027-01-09", "2027-01-10"))).doesNotThrowAnyException();
    }

    @Test
    void rejectsBadCoordinates() {
        assertThatThrownBy(() -> sandbox.validate(req(28.09, null, 10, 4, "2027-03-13", "2027-03-19"))).hasMessageContaining("together");
        assertThatThrownBy(() -> sandbox.validate(req(90.1, 0.0, 10, 4, "2027-03-13", "2027-03-19"))).hasMessageContaining("latitude");
        assertThatThrownBy(() -> sandbox.validate(req(0.0, -180.1, 10, 4, "2027-03-13", "2027-03-19"))).hasMessageContaining("longitude");
    }

    @Test
    void coordinatesAreRequiredOnlyOutsideMockMode() {
        assertThatThrownBy(() -> sandbox.validate(req(null, null, 10, 4, "2027-03-13", "2027-03-19"))).hasMessageContaining("coordinates");
        assertThatCode(() -> mock.validate(req(null, null, 10, 4, "2027-03-13", "2027-03-19"))).doesNotThrowAnyException();
    }

    @Test
    void rejectsOutOfBoundsRadiusGuestsAndDates() {
        assertThatThrownBy(() -> sandbox.validate(req(1.0, 1.0, 201, 4, "2027-03-13", "2027-03-19"))).hasMessageContaining("radiusKm");
        assertThatThrownBy(() -> sandbox.validate(req(1.0, 1.0, 10, 11, "2027-03-13", "2027-03-19"))).hasMessageContaining("guests");
        assertThatThrownBy(() -> sandbox.validate(req(1.0, 1.0, 10, 4, "2027-01-08", "2027-01-12"))).hasMessageContaining("past");
        assertThatThrownBy(() -> sandbox.validate(req(1.0, 1.0, 10, 4, "2027-03-13", "2027-03-13"))).hasMessageContaining("after");
        assertThatThrownBy(() -> sandbox.validate(req(1.0, 1.0, 10, 4, "2027-03-13", "2027-03-10"))).hasMessageContaining("after");
        assertThatThrownBy(() -> sandbox.validate(req(1.0, 1.0, 10, 4, "2027-03-13", "2027-08-19"))).hasMessageContaining("nights");
    }
}
