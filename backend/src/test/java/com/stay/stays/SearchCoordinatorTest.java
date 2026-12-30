package com.stay.stays;

import com.stay.provider.*;
import com.stay.provider.liteapi.LiteApiProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SearchCoordinatorTest {

    private static final TripSearchCriteria CRITERIA = new TripSearchCriteria(new BigDecimal("1.0"), new BigDecimal("2.0"),
            10_000, LocalDate.parse("2027-03-01"), LocalDate.parse("2027-03-03"), 2, "EUR", "EE", 40, "Any");

    static class MutableClock extends Clock {
        final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2027-01-01T00:00:00Z"));
        public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId zone) { return this; }
        public Instant instant() { return now.get(); }
        void advance(long seconds) { now.updateAndGet(i -> i.plusSeconds(seconds)); }
    }

    private static LiteApiProperties props(int ttl) {
        return new LiteApiProperties("k", LiteApiProperties.DEFAULT_BASE_URL, "EUR", "EE", 40, 1, 1, 1, 1, 0, 1, 4, 2, 5, ttl, 5);
    }

    private static class CountingProvider implements AccommodationProvider {
        final AtomicInteger calls = new AtomicInteger();
        final MutableClock clock;
        volatile CountDownLatch gate;
        volatile RuntimeException failure;
        CountingProvider(MutableClock clock) { this.clock = clock; }
        public StaySource source() { return StaySource.LITEAPI_SANDBOX; }
        public SearchResult search(TripSearchCriteria c) {
            calls.incrementAndGet();
            try { if (gate != null) gate.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            if (failure != null) throw failure;
            return new SearchResult(StaySource.LITEAPI_SANDBOX, List.of(), clock.instant());
        }
    }

    @Test
    void cachesWithinTtlAndExpiresAfter() {
        var clock = new MutableClock();
        var p = new CountingProvider(clock);
        var c = new SearchCoordinator(p, clock, props(300), 0);

        c.search(CRITERIA, false);
        c.search(CRITERIA, false);
        assertThat(p.calls.get()).isEqualTo(1);
        assertThat(c.peek(CRITERIA)).isNotNull();

        clock.advance(301);
        assertThat(c.peek(CRITERIA)).as("expired quotes are never served as current").isNull();
        c.search(CRITERIA, false);
        assertThat(p.calls.get()).isEqualTo(2);
    }

    @Test
    void differentDatesOrPartyAreDifferentSearches() {
        var clock = new MutableClock();
        var p = new CountingProvider(clock);
        var c = new SearchCoordinator(p, clock, props(300), 0);
        c.search(CRITERIA, false);
        c.search(new TripSearchCriteria(CRITERIA.latitude(), CRITERIA.longitude(), 10_000,
                LocalDate.parse("2027-04-01"), LocalDate.parse("2027-04-03"), 2, "EUR", "EE", 40, "Any"), false);
        c.search(new TripSearchCriteria(CRITERIA.latitude(), CRITERIA.longitude(), 10_000,
                CRITERIA.checkin(), CRITERIA.checkout(), 3, "EUR", "EE", 40, "Any"), false);
        assertThat(p.calls.get()).isEqualTo(3);
    }

    @Test
    void forcedRefreshIsThrottled() {
        var clock = new MutableClock();
        var p = new CountingProvider(clock);
        var c = new SearchCoordinator(p, clock, props(300), 10);
        c.search(CRITERIA, false);
        c.search(CRITERIA, true);
        assertThat(p.calls.get()).as("refresh right after a search reuses it").isEqualTo(1);
        clock.advance(11);
        c.search(CRITERIA, true);
        assertThat(p.calls.get()).isEqualTo(2);
    }

    @Test
    void concurrentCallersShareOneInFlightSearch() throws Exception {
        var clock = new MutableClock();
        var p = new CountingProvider(clock);
        p.gate = new CountDownLatch(1);
        var c = new SearchCoordinator(p, clock, props(300), 0);
        ExecutorService pool = Executors.newFixedThreadPool(5);
        try {
            List<Future<?>> fs = new java.util.ArrayList<>();
            for (int i = 0; i < 5; i++) fs.add(pool.submit(() -> c.search(CRITERIA, false)));
            Thread.sleep(300);
            p.gate.countDown();
            for (var f : fs) f.get(5, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(p.calls.get()).isEqualTo(1);
    }

    @Test
    void failuresAreNotCachedAndPropagateToAllWaiters() {
        var clock = new MutableClock();
        var p = new CountingProvider(clock);
        p.failure = new ProviderException(ProviderException.Kind.UPSTREAM_ERROR, "down");
        var c = new SearchCoordinator(p, clock, props(300), 0);
        assertThatThrownBy(() -> c.search(CRITERIA, false)).isInstanceOf(ProviderException.class);
        p.failure = null;
        c.search(CRITERIA, false);
        assertThat(p.calls.get()).isEqualTo(2);
    }
}
