CREATE TABLE IF NOT EXISTS public.message_hidden_for_users (
    user_id BIGINT NOT NULL REFERENCES public.users (id) ON DELETE CASCADE,
    message_id BIGINT NOT NULL REFERENCES public.messages (id) ON DELETE CASCADE,
    hidden_at TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id, message_id)
);
CREATE INDEX IF NOT EXISTS idx_message_hidden_for_users_message
    ON public.message_hidden_for_users (message_id);
ALTER TABLE public.message_hidden_for_users ENABLE ROW LEVEL SECURITY;
