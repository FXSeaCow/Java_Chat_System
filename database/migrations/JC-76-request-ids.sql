ALTER TABLE public.messages ADD COLUMN IF NOT EXISTS client_request_id UUID;
ALTER TABLE public.conversations ADD COLUMN IF NOT EXISTS client_request_id UUID;

CREATE UNIQUE INDEX IF NOT EXISTS uq_messages_client_request
    ON public.messages (sender_id, client_request_id) WHERE client_request_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_conversations_client_request
    ON public.conversations (created_by, client_request_id) WHERE client_request_id IS NOT NULL;
