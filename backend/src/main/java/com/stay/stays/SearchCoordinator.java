package com.stay.stays;

import com.stay.provider.*;
import com.stay.provider.liteapi.LiteApiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs provider searches with (a) one in-flight search per fingerprint (concurrent callers share it),
 * (b) a bounded in-memory cache with a short TTL, which is also the home of trip-specific quotes, and
 * (c) a minimum interval between forced refreshes so a client cannot hammer the provider.
 * Quotes are never persisted: after the TTL (or a restart) they are "expired" and must be refreshed.
 */
@Component
public class SearchCoordinator {

    private static final Logger log = LoggerFactory.getLogger(SearchCoordinator.class);
    private static final int MAX_CACHE_ENTRIES = 100;

    /** A search outcome indexed by property id. */
    public record CachedSearch(SearchResult result, Map<String, ProviderListing> byExternalId) {
        static CachedSearch of(SearchResult r) {
            Map<String, ProviderListing> m = new HashMap<>();
            r.listings().forEach(l -> m.putIfAbsent(l.property().externalId(), l));
            return new CachedSearch(r, m);
        }
    }

    private final AccommodationProvider provider;
    private final Clock clock;
    private final Duration ttl;
    private final Duration minRefreshInterval;
    private final Map<String, CachedSearch> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CachedSearch> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });
    private final Map<String, CompletableFuture<CachedSearch>> inFlight = new ConcurrentHashMap<>();

    public SearchCoordinator(AccommodationProvider provider, Clock clock, LiteApiProperties props,
                             @Value("${stay.deck.min-refresh-interval-seconds:10}") int minRefreshIntervalSeconds) {
        this.provider = provider;
        this.clock = clock;
        this.ttl = Duration.ofSeconds(Math.max(0, props.quoteTtlSeconds()));
        this.minRefreshInterval = Duration.ofSeconds(Math.max(0, minRefreshIntervalSeconds));
    }

    public StaySource source() {
        return provider.source();
    }

    /** Fresh cached result for these criteria, or null. */
    public CachedSearch peek(TripSearchCriteria c) {
        CachedSearch hit = cache.get(c.fingerprint(provider.source()));
        return hit != null && isFresh(hit) ? hit : null;
    }

    public CachedSearch search(TripSearchCriteria c, boolean force) {
        String key = c.fingerprint(provider.source());

        CachedSearch hit = cache.get(key);
        if (hit != null) {
            boolean fresh = isFresh(hit);
            boolean tooSoon = force && age(hit).compareTo(minRefreshInterval) < 0;
            if ((fresh && !force) || tooSoon) return hit;
        }

        CompletableFuture<CachedSearch> mine = new CompletableFuture<>();
        CompletableFuture<CachedSearch> existing = inFlight.putIfAbsent(key, mine);
        if (existing != null) {
            try {
                return existing.join();
            } catch (CompletionException e) {
                if (e.getCause() instanceof RuntimeException re) throw re;
                throw e;
            }
        }
        try {
            CachedSearch fresh = CachedSearch.of(provider.search(c));
            if (!ttl.isZero()) cache.put(key, fresh);
            mine.complete(fresh);
            return fresh;
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            inFlight.remove(key, mine);
        }
    }

    public Optional<ProviderProperty> fetchDetails(String externalId) {
        return provider.fetchDetails(externalId);
    }

    private boolean isFresh(CachedSearch s) {
        return age(s).compareTo(ttl) < 0;
    }

    private Duration age(CachedSearch s) {
        return Duration.between(s.result().fetchedAt(), clock.instant());
    }

    /** Test hook. */
    public void clear() {
        cache.clear();
    }
}
