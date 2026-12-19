-- Existing URL values remain valid alongside uploaded JPEG thumbnails.
ALTER TABLE public.users ALTER COLUMN avatar_url TYPE TEXT;
