package com.stay.matches;

import com.stay.analytics.AnalyticsEvent;
import com.stay.analytics.AnalyticsLogger;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.UUID;

import static com.stay.analytics.AnalyticsLogger.fields;

/**
 * Detects the moment a stay becomes a match and emits {@code match_created} exactly once per (trip, stay).
 *
 * Called after a like has been committed. The like count is read after that commit, so of two concurrent likes at
 * least the later one sees both and no match is missed; the {@code trip_matches} primary key (INSERT … ON CONFLICT
 * DO NOTHING) lets only one caller win, so a concurrent pair, a retried request or an unlike → re-like never
 * produces a second event.
 */
@Component
public class MatchTracker {

    private final JdbcClient jdbc;
    private final AnalyticsLogger analytics;

    public MatchTracker(JdbcClient jdbc, AnalyticsLogger analytics) {
        this.jdbc = jdbc;
        this.analytics = analytics;
    }

    /** @return true if this call recorded a new match (and emitted the event). */
    public boolean onLikeCommitted(UUID tripId, UUID stayId, UUID userId, String source) {
        int likes = jdbc.sql("SELECT COUNT(*) FROM swipes WHERE trip_id = :t AND stay_id = :s AND liked = true")
                .param("t", tripId).param("s", stayId).query(Integer.class).single();
        if (likes < MatchService.MIN_LIKES_FOR_MATCH) return false;

        int inserted = jdbc.sql("INSERT INTO trip_matches (trip_id, stay_id) VALUES (:t, :s) ON CONFLICT DO NOTHING")
                .param("t", tripId).param("s", stayId).update();
        if (inserted == 0) return false;

        int members = jdbc.sql("SELECT COUNT(*) FROM trip_members WHERE trip_id = :t")
                .param("t", tripId).query(Integer.class).single();
        analytics.emit(AnalyticsEvent.MATCH_CREATED, fields(
                "tripId", tripId, "stayId", stayId, "userId", userId,
                "likeCount", likes, "memberCount", members, "source", source));
        return true;
    }
}
