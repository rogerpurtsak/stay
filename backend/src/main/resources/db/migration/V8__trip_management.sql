-- Issue #57: edit trip, delete trip (soft delete + purge), shared deck filters.

-- Soft delete: a deleted trip is hidden everywhere and answers 410; a scheduled job purges it after the
-- retention period (ON DELETE CASCADE then removes members, swipes, candidates, matches, items, changes).
ALTER TABLE trips ADD COLUMN deleted_at TIMESTAMP;
CREATE INDEX idx_trips_deleted_at ON trips (deleted_at) WHERE deleted_at IS NOT NULL;

-- Shared deck filters (any member may change them). NULL = no filter.
-- The budget is per night, in the server's display currency (LITEAPI_CURRENCY; the demo data is EUR).
ALTER TABLE trips ADD COLUMN filter_max_price_per_night NUMERIC(10, 2);
ALTER TABLE trips ADD COLUMN filter_min_stars INTEGER;
ALTER TABLE trips ADD COLUMN filter_sort VARCHAR(20) NOT NULL DEFAULT 'RECOMMENDED';
ALTER TABLE trips ADD CONSTRAINT chk_trips_filter_sort CHECK (filter_sort IN ('RECOMMENDED', 'PRICE_ASC'));
ALTER TABLE trips ADD CONSTRAINT chk_trips_filter_min_stars CHECK (filter_min_stars BETWEEN 1 AND 5);
ALTER TABLE trips ADD CONSTRAINT chk_trips_filter_max_price CHECK (filter_max_price_per_night > 0);

-- Deck versioning: every edit that changes the search bumps deck_version. The deck is (re)searched when
-- deck_searched_version lags behind, and a search started for an older version is never persisted.
ALTER TABLE trips ADD COLUMN deck_version INTEGER NOT NULL DEFAULT 0;
ALTER TABLE trips ADD COLUMN deck_searched_version INTEGER NOT NULL DEFAULT 0;

-- What members changed, for the trip's activity timeline. Names are the member's display name at the time.
CREATE TABLE trip_changes (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    trip_id     UUID NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    actor_name  VARCHAR(255),
    kind        VARCHAR(30) NOT NULL,
    description TEXT NOT NULL,
    created_at  TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX idx_trip_changes_trip ON trip_changes (trip_id, created_at);

-- The fictional demo listings had no star class, so a star filter would empty the mock deck.
-- Give them a deterministic demo class from their (equally fictional) nightly price.
UPDATE stays SET star_rating = CASE WHEN price_from < 80 THEN 3 WHEN price_from < 150 THEN 4 ELSE 5 END
WHERE source = 'MOCK' AND star_rating IS NULL AND price_from IS NOT NULL;
