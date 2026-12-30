-- Two seed images returned 404 on Unsplash; replace with working ones.
UPDATE stay_images
SET image_url = 'https://images.unsplash.com/photo-1555990793-da11153b2473?w=800&auto=format&fit=crop'
WHERE image_url LIKE '%photo-1555990538-c56a4e939018%';

UPDATE stay_images
SET image_url = 'https://images.unsplash.com/photo-1601581875309-fafbf2d3ed3a?w=800&auto=format&fit=crop'
WHERE image_url LIKE '%photo-1580237072353-751a8a5b2561%';
