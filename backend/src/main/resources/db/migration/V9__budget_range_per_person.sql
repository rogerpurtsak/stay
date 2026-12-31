-- The budget filter becomes a price range per person per night (whole-stay price / nights / guests),
-- like the price slider on booking sites. A single nightly maximum had a different meaning, so it is cleared.
ALTER TABLE trips DROP CONSTRAINT chk_trips_filter_max_price;
ALTER TABLE trips RENAME COLUMN filter_max_price_per_night TO filter_max_price_per_person;
UPDATE trips SET filter_max_price_per_person = NULL;
ALTER TABLE trips ADD COLUMN filter_min_price_per_person NUMERIC(10, 2);

ALTER TABLE trips ADD CONSTRAINT chk_trips_filter_price_range CHECK (
    (filter_min_price_per_person IS NULL OR filter_min_price_per_person > 0) AND
    (filter_max_price_per_person IS NULL OR filter_max_price_per_person > 0) AND
    (filter_min_price_per_person IS NULL OR filter_max_price_per_person IS NULL
        OR filter_min_price_per_person <= filter_max_price_per_person));
