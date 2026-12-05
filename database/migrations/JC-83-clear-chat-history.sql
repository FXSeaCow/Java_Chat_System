ALTER TABLE public.conversation_members
    ADD COLUMN IF NOT EXISTS cleared_through_message_id BIGINT NOT NULL DEFAULT 0;
