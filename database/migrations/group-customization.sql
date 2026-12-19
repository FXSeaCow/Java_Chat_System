BEGIN;
ALTER TABLE public.conversation_members ADD COLUMN IF NOT EXISTS nickname VARCHAR(50);
ALTER TABLE public.group_details ALTER COLUMN avatar_url TYPE TEXT;
COMMIT;
