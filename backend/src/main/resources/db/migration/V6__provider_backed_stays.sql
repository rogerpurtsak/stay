-- Provider identity for stays: (source, external_id) is the stable property identity.
-- Existing rows are the fictional seed data; they become source MOCK with their UUID as external id,
-- so UUIDs, foreign keys, swipes and matches are all preserved.
ALTER TABLE stays ADD COLUMN source VARCHAR(30) NOT NULL DEFAULT 'MOCK';
ALTER TABLE stays ADD COLUMN external_id VARCHAR(128);
ALTER TABLE stays ADD COLUMN address TEXT;
ALTER TABLE stays ADD COLUMN star_rating INTEGER;
ALTER TABLE stays ADD COLUMN review_count INTEGER;
ALTER TABLE stays ADD COLUMN content_updated_at TIMESTAMP;
ALTER TABLE stays ADD COLUMN details_fetched_at TIMESTAMP;

UPDATE stays SET external_id = id::text WHERE external_id IS NULL;
ALTER TABLE stays ALTER COLUMN external_id SET NOT NULL;
ALTER TABLE stays ADD CONSTRAINT uq_stays_source_external UNIQUE (source, external_id);
ALTER TABLE stays ADD CONSTRAINT chk_stays_source CHECK (source IN ('MOCK', 'LITEAPI_SANDBOX'));

-- Trip-scoped candidate deck: stable membership and order, shared by all members of a trip.
-- Prices/availability are deliberately NOT stored here (they are short-lived, trip-specific quotes).
CREATE TABLE trip_candidates (
    trip_id    UUID NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    stay_id    UUID NOT NULL REFERENCES stays(id) ON DELETE CASCADE,
    position   INTEGER NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    PRIMARY KEY (trip_id, stay_id)
);
CREATE UNIQUE INDEX uq_trip_candidates_position ON trip_candidates (trip_id, position);
CREATE INDEX idx_stay_images_stay ON stay_images (stay_id, sort_order);
