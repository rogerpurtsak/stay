-- Remove duplicate user members before adding constraint (keep earliest joined)
DELETE FROM trip_members a USING trip_members b
WHERE a.id > b.id
  AND a.trip_id = b.trip_id
  AND a.user_id = b.user_id
  AND a.user_id IS NOT NULL;

-- Prevent duplicate user members per trip (guests with NULL user_id are allowed duplicates)
CREATE UNIQUE INDEX uq_trip_members_user ON trip_members (trip_id, user_id) WHERE user_id IS NOT NULL;

-- Update placeholder booking URLs to city-level search pages
UPDATE stays
SET booking_url = 'https://www.booking.com/searchresults.html?ss=' ||
    REPLACE(SPLIT_PART(location_name, ', ', 1), ' ', '+')
WHERE booking_url = 'https://booking.com';
