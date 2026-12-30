package com.stay.provider.liteapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stay.provider.TripSearchCriteria;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** Builds a provider wired to a MockRestServiceServer with a fake clock, so tests never sleep or hit the network. */
final class LiteApiTestSupport {

    static final String DUMMY_KEY = "test-dummy-key-do-not-leak";
    static final String BASE = "https://api.liteapi.travel/v3.0";
    static final Clock CLOCK = Clock.fixed(Instant.parse("2027-01-10T10:00:00Z"), ZoneOffset.UTC);

    final MockRestServiceServer server;
    final LiteApiAccommodationProvider provider;
    final List<Long> sleeps = new ArrayList<>();
    final AtomicLong nanos = new AtomicLong();

    LiteApiTestSupport() {
        this(props());
    }

    LiteApiTestSupport(LiteApiProperties props) {
        RestClient.Builder builder = RestClient.builder();
        this.server = MockRestServiceServer.bindTo(builder).build();
        LiteApiClient client = new LiteApiClient(builder.build(), new ObjectMapper(), props,
                ms -> { sleeps.add(ms); nanos.addAndGet(ms * 1_000_000); }, nanos::get);
        this.provider = new LiteApiAccommodationProvider(client, props, CLOCK);
    }

    static LiteApiProperties props() {
        return new LiteApiProperties(DUMMY_KEY, BASE, "EUR", "EE", 40, 3000, 8, 15000, 20000,
                1, 2000, 4, 2, 5, 300, 5);
    }

    /** 6 nights, 4 adults, 10 km around (28.092, -16.736). */
    static TripSearchCriteria criteria() {
        return new TripSearchCriteria(new BigDecimal("28.092"), new BigDecimal("-16.736"), 10_000,
                LocalDate.parse("2027-03-13"), LocalDate.parse("2027-03-19"), 4, "EUR", "EE", 40, "Any");
    }

    static String fixture(String name) {
        try {
            return new String(new ClassPathResource("liteapi/" + name).getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
