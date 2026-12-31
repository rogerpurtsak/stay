package com.stay.trips;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Human-readable record of edits and filter changes for the trip's activity timeline. */
@Component
public class TripChangeLog {

    public static final String TRIP_UPDATED = "TRIP_UPDATED";
    public static final String FILTERS_CHANGED = "FILTERS_CHANGED";

    private final JdbcClient jdbc;

    public TripChangeLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(UUID tripId, String actorName, String kind, String description) {
        jdbc.sql("INSERT INTO trip_changes (trip_id, actor_name, kind, description) VALUES (:t, :a, :k, :d)")
                .param("t", tripId).param("a", actorName).param("k", kind).param("d", description).update();
    }
}
