-- Add Google as an authentication identity. Existing password accounts remain valid.
ALTER TABLE public.users
    ADD COLUMN IF NOT EXISTS google_subject VARCHAR(255);

CREATE UNIQUE INDEX IF NOT EXISTS uk_users_google_subject
    ON public.users (google_subject)
    WHERE google_subject IS NOT NULL;
