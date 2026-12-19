package com.javachat.shared.model;

import java.time.Instant;

public record ConversationMember(
        long conversationId,
        long userId,
        MemberRole role,
        Instant joinedAt,
        Instant leftAt,
        Instant lastReadAt,
        String nickname) {
    public ConversationMember(long conversationId, long userId, MemberRole role, Instant joinedAt,
                              Instant leftAt, Instant lastReadAt) {
        this(conversationId, userId, role, joinedAt, leftAt, lastReadAt, null);
    }
}
