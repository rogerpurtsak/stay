-- One row per (trip, stay) the first time it became a match (>= 2 members liked it).
-- Used only to emit the match_created analytics event exactly once, even under concurrent likes or
-- unlike/re-like. The Matches screen is still computed live from swipes; this table is not read by it.
CREATE TABLE trip_matches (
    trip_id    UUID NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    stay_id    UUID NOT NULL REFERENCES stays(id) ON DELETE CASCADE,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    PRIMARY KEY (trip_id, stay_id)
);

-- Matches that already exist before this migration are recorded so they never produce a late match_created.
INSERT INTO trip_matches (trip_id, stay_id)
SELECT trip_id, stay_id FROM swipes WHERE liked = true
GROUP BY trip_id, stay_id HAVING COUNT(*) >= 2;
