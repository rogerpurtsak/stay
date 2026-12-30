package com.stay.provider.liteapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stay.provider.*;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * OPT-IN live smoke test against the real LiteAPI sandbox. Not part of the default run / CI:
 *
 *   LITEAPI_SANDBOX_KEY=... ./gradlew test -PliteapiSmoke
 *
 * It performs exactly one POST /hotels/rates (plus the documented bounded metadata fallbacks if needed),
 * never books anything, and prints only a redacted summary (status, counts, source, price summary).
 * Coordinates default to central Tallinn; override with SMOKE_LAT / SMOKE_LON / SMOKE_RADIUS_M.
 */
@Tag("liteapi-smoke")
class LiteApiSandboxSmokeTest {

    @Test
    void sandboxReturnsProviderBackedHotelsWithPrices() {
        String key = System.getenv("LITEAPI_SMOKE_KEY");
        assertThat(key).as("set LITEAPI_SANDBOX_KEY to run the sandbox smoke test").isNotBlank();

        var props = new LiteApiProperties(key, LiteApiProperties.DEFAULT_BASE_URL, "EUR", "EE", 10,
                3000, 8, 15000, 20000, 1, 2000, 4, 2, 5, 300, 5);
        props.validateForSandbox();
        var provider = LiteApiAccommodationProvider.create(props, new ObjectMapper(), Clock.systemUTC());

        LocalDate checkin = LocalDate.now().plusDays(60);
        var criteria = new TripSearchCriteria(
                new BigDecimal(System.getenv().getOrDefault("SMOKE_LAT", "59.437")),
                new BigDecimal(System.getenv().getOrDefault("SMOKE_LON", "24.7536")),
                Integer.parseInt(System.getenv().getOrDefault("SMOKE_RADIUS_M", "10000")),
                checkin, checkin.plusDays(3), 2, "EUR", "EE", 10, "Any");

        SearchResult result = provider.search(criteria);

        System.out.println("[liteapi-smoke] source=" + result.source() + " listings=" + result.listings().size());
        result.listings().stream().limit(3).forEach(l -> System.out.println("[liteapi-smoke] id=" + l.property().externalId()
                + " name=\"" + l.property().name() + "\" images=" + l.property().imageUrls().size()
                + " rating=" + l.property().rating() + " total=" + l.quote().total() + " " + l.quote().currency()
                + " nightly=" + l.quote().nightly() + " tax=" + l.quote().taxStatus()));

        assertThat(result.source()).isEqualTo(StaySource.LITEAPI_SANDBOX);
        assertThat(result.listings()).as("sandbox returned no priced hotels for these coordinates/dates").isNotEmpty();
        result.listings().forEach(l -> {
            assertThat(l.property().name()).isNotBlank();
            assertThat(l.quote().total()).isPositive();
            assertThat(l.quote().currency()).isEqualTo("EUR");
        });
    }
}
