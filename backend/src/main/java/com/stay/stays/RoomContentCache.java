package com.stay.stays;

import com.stay.provider.ProviderRoom;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Short-lived, bounded, in-memory cache of hotel room content (photos, beds, sizes). Deliberately not in the
 * database: room content is only held transiently (see README "Data retention"); after expiry or a restart it
 * is re-fetched lazily for the few cards being looked at.
 */
@Component
public class RoomContentCache {

    private static final Duration TTL = Duration.ofHours(6);
    private static final int MAX_ENTRIES = 300;

    private record Entry(Instant at, List<ProviderRoom> rooms) {}

    private final Clock clock;
    private final Map<String, Entry> cache = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Entry> eldest) {
            return size() > MAX_ENTRIES;
        }
    });

    public RoomContentCache(Clock clock) {
        this.clock = clock;
    }

    public void put(String source, String hotelId, List<ProviderRoom> rooms) {
        cache.put(source + "|" + hotelId, new Entry(clock.instant(), rooms == null ? List.of() : rooms));
    }

    public Optional<List<ProviderRoom>> get(String source, String hotelId) {
        Entry e = cache.get(source + "|" + hotelId);
        if (e == null || Duration.between(e.at(), clock.instant()).compareTo(TTL) > 0) return Optional.empty();
        return Optional.of(e.rooms());
    }
}
