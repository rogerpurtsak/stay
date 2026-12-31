package com.stay.trips;

import com.stay.analytics.AnalyticsEvent;
import com.stay.analytics.AnalyticsLogger;
import com.stay.stays.SearchCriteriaFactory;
import com.stay.users.User;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import static com.stay.analytics.AnalyticsLogger.fields;

/**
 * Issue #57: edit a trip (owner), change its shared filters (any member), delete it (owner).
 *
 * Each operation first takes the trip row lock, so edits, filter changes, deletes and deck persistence
 * ({@code CandidateStore.persist} locks the same row) are serialized per trip.
 *
 * What an edit does to the deck:
 * - dates, destination or guests changed: the prices, availability and offered rooms are all different, so every
 *   vote, like and match of the trip is reset and the deck is rebuilt from a new search;
 * - only the radius changed: votes stay. A smaller radius removes the provider properties now outside it (with their
 *   votes); a larger one appends newly found properties on the next deck load.
 * Any search-affecting edit bumps {@code deck_version}, which also discards a search still running for the old trip.
 */
@Service
public class TripManagementService {

    public record UpdateResult(boolean changed, List<String> changedFields, boolean votesReset, int removedStays) {}

    private static final BigDecimal MAX_BUDGET = BigDecimal.valueOf(100_000);

    private final JdbcClient jdbc;
    private final TripRepository trips;
    private final TripAccessService access;
    private final TripValidator validator;
    private final TripChangeLog changeLog;
    private final AnalyticsLogger analytics;
    private final SearchCriteriaFactory criteria;
    private final Clock clock;

    public TripManagementService(JdbcClient jdbc, TripRepository trips, TripAccessService access,
                                 TripValidator validator, TripChangeLog changeLog, AnalyticsLogger analytics,
                                 SearchCriteriaFactory criteria, Clock clock) {
        this.jdbc = jdbc;
        this.trips = trips;
        this.access = access;
        this.validator = validator;
        this.changeLog = changeLog;
        this.analytics = analytics;
        this.criteria = criteria;
        this.clock = clock;
    }

    /** Row lock first, then a fresh load: the checks below always see the latest committed trip. */
    private void lock(UUID tripId) {
        jdbc.sql("SELECT id FROM trips WHERE id = :t FOR UPDATE").param("t", tripId).query(UUID.class).optional();
    }

    @Transactional
    public UpdateResult update(UUID tripId, User user, UpdateTripRequest r) {
        if (r == null) throw new IllegalArgumentException("Nothing to update");
        lock(tripId);
        Trip trip = access.requireOwner(tripId, user);

        boolean newPlace = r.locationName() != null;
        if (!newPlace && (r.latitude() != null || r.longitude() != null)) {
            throw new IllegalArgumentException("A new destination needs its locationName together with its coordinates");
        }
        String location = newPlace ? r.locationName().trim() : trip.getLocationName();
        BigDecimal lat = newPlace ? r.latitude() : trip.getLatitude();
        BigDecimal lon = newPlace ? r.longitude() : trip.getLongitude();
        int radius = r.radiusKm() != null ? r.radiusKm() : trip.getRadiusKm();
        int guests = r.guests() != null ? r.guests() : trip.getGuests();
        var start = r.startDate() != null ? r.startDate() : trip.getStartDate();
        var end = r.endDate() != null ? r.endDate() : trip.getEndDate();

        boolean placeChanged = !location.equals(trip.getLocationName()) || !same(lat, trip.getLatitude()) || !same(lon, trip.getLongitude());
        boolean datesChanged = !start.equals(trip.getStartDate()) || !end.equals(trip.getEndDate());
        boolean guestsChanged = guests != trip.getGuests();
        boolean radiusChanged = radius != trip.getRadiusKm();
        if (!placeChanged && !datesChanged && !guestsChanged && !radiusChanged) {
            return new UpdateResult(false, List.of(), false, 0);
        }

        validator.validate(new CreateTripRequest(location, lat, lon, radius, guests,
                trip.getVibe() == null ? "Any" : trip.getVibe(), start, end));

        int oldRadius = trip.getRadiusKm();
        trip.setLocationName(location);
        trip.setLatitude(lat);
        trip.setLongitude(lon);
        trip.setRadiusKm(radius);
        trip.setGuests(guests);
        trip.setStartDate(start);
        trip.setEndDate(end);
        trip.setUpdatedAt(Instant.now(clock));
        trips.saveAndFlush(trip);

        List<String> changed = new ArrayList<>();
        if (datesChanged) changed.add("dates");
        if (placeChanged) changed.add("destination");
        if (guestsChanged) changed.add("guests");
        if (radiusChanged) changed.add("radius");

        boolean reset = datesChanged || placeChanged || guestsChanged;
        int removed = 0;
        if (reset) {
            resetVotesAndDeck(tripId);
        } else if (radius < oldRadius && lat != null && lon != null) {
            removed = pruneOutsideRadius(tripId, lat, lon, radius);
        }
        jdbc.sql("UPDATE trips SET deck_version = deck_version + 1 WHERE id = :t").param("t", tripId).update();

        changeLog.record(tripId, user.getDisplayName(), TripChangeLog.TRIP_UPDATED,
                describeEdit(user.getDisplayName(), changed, radius, reset));
        analytics.emit(AnalyticsEvent.TRIP_UPDATED, fields(
                "tripId", tripId, "userId", user.getId(), "changed", String.join(",", changed),
                "votesReset", reset, "removedStays", removed));
        return new UpdateResult(true, changed, reset, removed);
    }

    @Transactional
    public TripFilters setFilters(UUID tripId, User user, TripFiltersRequest r) {
        if (r == null) throw new IllegalArgumentException("filters are required");
        lock(tripId);
        Trip trip = access.requireMember(tripId, user);

        BigDecimal minPrice = budget(r.minPricePerPerson(), "minPricePerPerson");
        BigDecimal maxPrice = budget(r.maxPricePerPerson(), "maxPricePerPerson");
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new IllegalArgumentException("minPricePerPerson cannot be above maxPricePerPerson");
        }
        if (r.minStars() != null && (r.minStars() < 1 || r.minStars() > 5)) {
            throw new IllegalArgumentException("minStars must be between 1 and 5");
        }
        String sort = r.sort() == null || r.sort().isBlank() ? "RECOMMENDED" : r.sort().toUpperCase(Locale.ROOT);
        if (!sort.equals("RECOMMENDED") && !sort.equals("PRICE_ASC")) {
            throw new IllegalArgumentException("sort must be RECOMMENDED or PRICE_ASC");
        }
        boolean same = same(minPrice, trip.getFilterMinPricePerPerson())
                && same(maxPrice, trip.getFilterMaxPricePerPerson())
                && Objects.equals(r.minStars(), trip.getFilterMinStars())
                && sort.equals(trip.getFilterSort());
        String currency = criteria.currency();
        if (same) return TripFilters.of(trip, currency);

        trip.setFilterMinPricePerPerson(minPrice);
        trip.setFilterMaxPricePerPerson(maxPrice);
        trip.setFilterMinStars(r.minStars());
        trip.setFilterSort(sort);
        trip.setUpdatedAt(Instant.now(clock));
        trips.saveAndFlush(trip);

        TripFilters result = TripFilters.of(trip, currency);
        changeLog.record(tripId, user.getDisplayName(), TripChangeLog.FILTERS_CHANGED,
                user.getDisplayName() + (result.active() ? " changed the filters: " + describeFilters(result) : " cleared the filters"));
        analytics.emit(AnalyticsEvent.TRIP_FILTERS_CHANGED, fields(
                "tripId", tripId, "userId", user.getId(), "minPricePerPerson", minPrice, "maxPricePerPerson", maxPrice,
                "minStars", r.minStars(), "sort", sort, "currency", currency));
        return result;
    }

    /** Soft delete: hidden for every member at once, invite answers 410; purged later by {@link TripPurgeJob}. */
    @Transactional
    public void delete(UUID tripId, User user) {
        lock(tripId);
        Trip trip = access.requireOwner(tripId, user);
        trip.setDeletedAt(Instant.now(clock));
        trips.saveAndFlush(trip);
        int members = jdbc.sql("SELECT COUNT(*) FROM trip_members WHERE trip_id = :t").param("t", tripId)
                .query(Integer.class).single();
        analytics.emit(AnalyticsEvent.TRIP_DELETED, fields("tripId", tripId, "userId", user.getId(), "memberCount", members));
    }

    private void resetVotesAndDeck(UUID tripId) {
        jdbc.sql("DELETE FROM trip_matches WHERE trip_id = :t").param("t", tripId).update();
        jdbc.sql("DELETE FROM swipes WHERE trip_id = :t").param("t", tripId).update();
        jdbc.sql("DELETE FROM trip_candidates WHERE trip_id = :t").param("t", tripId).update();
    }

    /** Great-circle distance in km between the trip centre and a stay (stays without coordinates never match). */
    private static final String OUTSIDE = """
            s.source <> 'MOCK' AND s.latitude IS NOT NULL AND s.longitude IS NOT NULL AND
            6371 * 2 * ASIN(SQRT(
                POWER(SIN(RADIANS(s.latitude::float8 - :lat) / 2), 2) +
                COS(RADIANS(:lat)) * COS(RADIANS(s.latitude::float8)) *
                POWER(SIN(RADIANS(s.longitude::float8 - :lon) / 2), 2))) > :r
            """;

    private int pruneOutsideRadius(UUID tripId, BigDecimal lat, BigDecimal lon, int radiusKm) {
        String scope = "SELECT tc.stay_id FROM trip_candidates tc JOIN stays s ON s.id = tc.stay_id WHERE tc.trip_id = :t AND " + OUTSIDE;
        List<UUID> outside = jdbc.sql(scope)
                .param("t", tripId).param("lat", lat.doubleValue()).param("lon", lon.doubleValue()).param("r", radiusKm)
                .query(UUID.class).list();
        if (outside.isEmpty()) return 0;
        for (String table : List.of("trip_matches", "swipes", "trip_candidates")) {
            jdbc.sql("DELETE FROM " + table + " WHERE trip_id = :t AND stay_id IN (:ids)")
                    .param("t", tripId).param("ids", outside).update();
        }
        return outside.size();
    }

    private static BigDecimal budget(BigDecimal v, String name) {
        if (v == null) return null;
        if (v.signum() <= 0 || v.compareTo(MAX_BUDGET) > 0) {
            throw new IllegalArgumentException(name + " must be between 0 and " + MAX_BUDGET);
        }
        return v.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    static String describeEdit(String who, List<String> changed, int radiusKm, boolean reset) {
        List<String> words = changed.stream().map(c -> switch (c) {
            case "dates" -> "the dates";
            case "destination" -> "the destination";
            case "guests" -> "the number of guests";
            default -> "the search radius to " + radiusKm + " km";
        }).toList();
        String list = words.size() == 1 ? words.get(0)
                : String.join(", ", words.subList(0, words.size() - 1)) + " and " + words.get(words.size() - 1);
        return who + " changed " + list + (reset ? ". Everyone's votes were reset." : ".");
    }

    static String describeFilters(TripFilters f) {
        List<String> parts = new ArrayList<>();
        BigDecimal lo = f.minPricePerPerson(), hi = f.maxPricePerPerson();
        if (lo != null && hi != null) parts.add(money(lo, f.currency()) + "–" + money(hi, f.currency()) + " per person/night");
        else if (lo != null) parts.add("from " + money(lo, f.currency()) + " per person/night");
        else if (hi != null) parts.add("up to " + money(hi, f.currency()) + " per person/night");
        if (f.minStars() != null) parts.add(f.minStars() + "★+");
        if ("PRICE_ASC".equals(f.sort())) parts.add("cheapest first");
        return String.join(" · ", parts);
    }

    private static String money(BigDecimal amount, String currency) {
        String n = amount.stripTrailingZeros().scale() <= 0 ? amount.setScale(0, java.math.RoundingMode.UNNECESSARY).toPlainString()
                : amount.toPlainString();
        return switch (currency) {
            case "EUR" -> "€" + n;
            case "USD" -> "$" + n;
            case "GBP" -> "£" + n;
            default -> n + " " + currency;
        };
    }

}
