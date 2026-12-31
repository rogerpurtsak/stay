package com.stay.stays;

import com.stay.provider.ProviderListing;
import com.stay.provider.ProviderProperty;
import com.stay.provider.SearchResult;
import com.stay.provider.StaySource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

/**
 * Persistence for provider identities and the trip candidate deck. Every method is a short DB transaction:
 * callers must do their HTTP work first and only then call in here.
 *
 * What is stored per property: its identity (source, external id) and a minimal display snapshot
 * (name, place, coordinates, rating, description, photo URLs: URLs only, never image copies). There is no
 * price, availability or offer id in the database. See README "Data retention".
 */
@Component
public class CandidateStore {

    private final JdbcClient jdbc;

    public CandidateStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<UUID> candidateIds(UUID tripId) {
        return jdbc.sql("SELECT stay_id FROM trip_candidates WHERE trip_id = :t ORDER BY position")
                .param("t", tripId).query(UUID.class).list();
    }

    /** Identity + whether details were already fetched, read with SQL so no entity is cached in the request's session. */
    public record StayRef(String source, String externalId, boolean detailsFetched) {}

    @Transactional(readOnly = true)
    public Optional<StayRef> findRef(UUID stayId) {
        return jdbc.sql("SELECT source, external_id, (details_fetched_at IS NOT NULL) AS fetched FROM stays WHERE id = :id")
                .param("id", stayId)
                .query((rs, n) -> new StayRef(rs.getString("source"), rs.getString("external_id"), rs.getBoolean("fetched")))
                .optional();
    }

    @Transactional(readOnly = true)
    public boolean isCandidate(UUID tripId, UUID stayId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM trip_candidates WHERE trip_id = :t AND stay_id = :s)")
                .param("t", tripId).param("s", stayId).query(Boolean.class).single();
    }

    /**
     * Upserts the listings' identities (race-safe: unique (source, external_id) + ON CONFLICT) and appends the
     * ones not yet in the trip's deck, keeping existing positions. The trip row is locked so concurrent
     * refreshes of one trip serialize, and property rows are touched in external-id order so two trips
     * sharing hotels cannot deadlock.
     */
    @Transactional
    public void persist(UUID tripId, SearchResult result, int maxCandidates) {
        persist(tripId, result, maxCandidates, null);
    }

    /**
     * As above, but only if the trip's deck is still at {@code deckVersion} (null = don't check). A search that
     * started before the trip was edited is discarded instead of filling the new deck with the old dates' or
     * place's properties. On success the trip is marked as searched for that version.
     *
     * @return false if the search was stale (nothing written)
     */
    @Transactional
    public boolean persist(UUID tripId, SearchResult result, int maxCandidates, Integer deckVersion) {
        Integer current = jdbc.sql("SELECT deck_version FROM trips WHERE id = :t FOR UPDATE")
                .param("t", tripId).query(Integer.class).optional().orElse(null);
        if (deckVersion != null && !deckVersion.equals(current)) return false;

        StaySource source = result.source();
        Map<String, UUID> ids = new HashMap<>();
        result.listings().stream()
                .map(ProviderListing::property)
                .sorted(Comparator.comparing(ProviderProperty::externalId))
                .forEach(p -> {
                    UUID id = source == StaySource.MOCK ? lookup(source, p.externalId()) : upsert(source, p);
                    if (id != null) ids.put(p.externalId(), id);
                });

        Set<UUID> existing = new HashSet<>(candidateIds(tripId));
        int position = jdbc.sql("SELECT COALESCE(MAX(position), 0) FROM trip_candidates WHERE trip_id = :t")
                .param("t", tripId).query(Integer.class).single();
        int count = existing.size();

        for (ProviderListing l : result.listings()) {
            UUID id = ids.get(l.property().externalId());
            if (id == null || existing.contains(id)) continue;
            if (count >= maxCandidates) break;
            position++;
            count++;
            existing.add(id);
            jdbc.sql("INSERT INTO trip_candidates (trip_id, stay_id, position) VALUES (:t, :s, :p) "
                            + "ON CONFLICT (trip_id, stay_id) DO NOTHING")
                    .param("t", tripId).param("s", id).param("p", position).update();
        }
        if (deckVersion != null) {
            jdbc.sql("UPDATE trips SET deck_searched_version = :v WHERE id = :t")
                    .param("v", deckVersion).param("t", tripId).update();
        }
        return true;
    }

    /** Applies lazily fetched details (richer description and photos). Marks the row so it is fetched once. */
    @Transactional
    public void applyDetails(StaySource source, ProviderProperty p) {
        UUID id = lookup(source, p.externalId());
        if (id == null) return;
        jdbc.sql("UPDATE stays SET description = COALESCE(:d, description), star_rating = COALESCE(:sr, star_rating), "
                        + "review_count = COALESCE(:rc, review_count), rating = COALESCE(:r, rating), "
                        + "address = COALESCE(:a, address), details_fetched_at = now(), content_updated_at = now() "
                        + "WHERE id = :id")
                .param("d", p.description()).param("sr", p.starRating()).param("rc", p.reviewCount())
                .param("r", p.rating()).param("a", p.address()).param("id", id).update();
        if (p.imageUrls() != null && !p.imageUrls().isEmpty()) replaceImages(id, p.imageUrls());
    }

    private UUID lookup(StaySource source, String externalId) {
        return jdbc.sql("SELECT id FROM stays WHERE source = :s AND external_id = :e")
                .param("s", source.name()).param("e", externalId).query(UUID.class).optional().orElse(null);
    }

    private UUID upsert(StaySource source, ProviderProperty p) {
        record Row(UUID id, boolean detailed) {}
        Row row = jdbc.sql("""
                INSERT INTO stays (id, source, external_id, name, location_name, address, latitude, longitude,
                                   rating, description, star_rating, review_count, content_updated_at)
                VALUES (gen_random_uuid(), :source, :ext, :name, :loc, :addr, :lat, :lon,
                        :rating, :descr, :stars, :reviews, now())
                ON CONFLICT (source, external_id) DO UPDATE SET
                    name = EXCLUDED.name,
                    location_name = EXCLUDED.location_name,
                    address = COALESCE(EXCLUDED.address, stays.address),
                    latitude = EXCLUDED.latitude,
                    longitude = EXCLUDED.longitude,
                    rating = EXCLUDED.rating,
                    star_rating = COALESCE(EXCLUDED.star_rating, stays.star_rating),
                    review_count = EXCLUDED.review_count,
                    description = CASE WHEN stays.details_fetched_at IS NOT NULL
                                       THEN stays.description ELSE EXCLUDED.description END,
                    content_updated_at = now()
                RETURNING id, (details_fetched_at IS NOT NULL) AS detailed
                """)
                .param("source", source.name()).param("ext", p.externalId())
                .param("name", p.name()).param("loc", p.locationName() == null ? "" : p.locationName())
                .param("addr", p.address()).param("lat", p.latitude()).param("lon", p.longitude())
                .param("rating", p.rating()).param("descr", p.description())
                .param("stars", p.starRating()).param("reviews", p.reviewCount())
                .query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getBoolean("detailed")))
                .single();

        // rows enriched by a details lookup keep their richer photo set
        if (!row.detailed() && p.imageUrls() != null) replaceImages(row.id(), p.imageUrls());
        return row.id();
    }

    private void replaceImages(UUID stayId, List<String> urls) {
        jdbc.sql("DELETE FROM stay_images WHERE stay_id = :s").param("s", stayId).update();
        int order = 0;
        for (String url : urls) {
            jdbc.sql("INSERT INTO stay_images (id, stay_id, image_url, sort_order) "
                            + "VALUES (gen_random_uuid(), :s, :u, :o)")
                    .param("s", stayId).param("u", url).param("o", order++).update();
        }
    }
}
