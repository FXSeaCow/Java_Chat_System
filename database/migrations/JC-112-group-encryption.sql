BEGIN;

CREATE TABLE public.chat_user_public_keys (
    user_id BIGINT PRIMARY KEY REFERENCES public.users(id) ON DELETE CASCADE,
    public_key TEXT NOT NULL
);

ALTER TABLE public.group_details
    ADD COLUMN key_version BIGINT NOT NULL DEFAULT 0 CHECK (key_version >= 0);

CREATE TABLE public.chat_group_key_versions (
    conversation_id BIGINT NOT NULL REFERENCES public.group_details(conversation_id) ON DELETE CASCADE,
    key_version BIGINT NOT NULL CHECK (key_version > 0),
    PRIMARY KEY (conversation_id, key_version)
);

CREATE TABLE public.chat_group_key_envelopes (
    conversation_id BIGINT NOT NULL,
    key_version BIGINT NOT NULL,
    user_id BIGINT NOT NULL REFERENCES public.chat_user_public_keys(user_id) ON DELETE CASCADE,
    wrapped_key TEXT NOT NULL,
    PRIMARY KEY (conversation_id, key_version, user_id),
    FOREIGN KEY (conversation_id, key_version)
        REFERENCES public.chat_group_key_versions(conversation_id, key_version) ON DELETE CASCADE
);

ALTER TABLE public.messages
    ADD COLUMN group_key_version BIGINT,
    ADD COLUMN encryption_nonce TEXT,
    ADD CONSTRAINT ck_messages_encryption_metadata
        CHECK ((group_key_version IS NULL AND encryption_nonce IS NULL)
            OR (group_key_version IS NOT NULL AND encryption_nonce IS NOT NULL AND message_type = 'TEXT')),
    ADD CONSTRAINT fk_messages_group_key_version
        FOREIGN KEY (conversation_id, group_key_version)
        REFERENCES public.chat_group_key_versions(conversation_id, key_version);

CREATE UNIQUE INDEX uq_messages_group_nonce
    ON public.messages (conversation_id, group_key_version, encryption_nonce)
    WHERE group_key_version IS NOT NULL;

ALTER TABLE public.chat_user_public_keys ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_group_key_versions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_group_key_envelopes ENABLE ROW LEVEL SECURITY;

COMMIT;
