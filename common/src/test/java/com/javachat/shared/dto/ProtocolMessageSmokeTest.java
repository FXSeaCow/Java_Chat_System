package com.javachat.shared.dto;

import com.javachat.shared.protocol.MessageKind;
import com.javachat.shared.protocol.MessageType;
import com.javachat.shared.json.ProtocolJson;

import java.util.UUID;

/** Dependency-free smoke test; executable with plain javac/java. */
public final class ProtocolMessageSmokeTest {
    private ProtocolMessageSmokeTest() {
    }

    public static void main(String[] args) {
        var credentials = new AuthDtos.LoginRequest("an.nguyen", "super-secret-123", "JavaFX");
        var request = ProtocolMessage.request(
                MessageType.AUTH_LOGIN_REQUEST,
                UUID.randomUUID(),
                null,
                credentials);

        require(request.type().getKind() == MessageKind.REQUEST, "Wrong message kind");
        require(!request.toString().contains("super-secret-123"), "Password leaked into log output");

        var decoded = ProtocolJson.decode(ProtocolJson.encode(request));
        require(decoded.requestId().equals(request.requestId()), "JSON changed request ID");
        require(ProtocolJson.payload(decoded.payload(), AuthDtos.LoginRequest.class)
                .password().equals("super-secret-123"), "JSON lost login payload");
        var dates = new AuthDtos.ProfileUpdateRequest("An", null, null,
                java.time.LocalDate.of(2004, 3, 12), com.javachat.shared.model.Gender.FEMALE);
        var dateJson = ProtocolJson.encode(ProtocolMessage.request(
                MessageType.PROFILE_UPDATE_REQUEST, UUID.randomUUID(), "token", dates));
        require(dateJson.contains("\"dateOfBirth\":\"2004-03-12\""), "LocalDate is not ISO-8601");
        require(dateJson.contains("\"timestamp\":\""), "Instant is not serialized");
        require(ProtocolJson.payload(ProtocolJson.decode(dateJson).payload(),
                AuthDtos.ProfileUpdateRequest.class).dateOfBirth().equals(java.time.LocalDate.of(2004, 3, 12)),
                "LocalDate did not round-trip");

        var typing = ProtocolMessage.event(
                MessageType.TYPING_STARTED_EVENT,
                new ChatDtos.TypingEvent(4L, 1L));
        require(typing.requestId() == null, "Events must allow a null requestId");

        boolean rejected = false;
        try {
            ProtocolMessage.request(
                    MessageType.MESSAGE_CREATED_EVENT,
                    UUID.randomUUID(),
                    null,
                    new ChatDtos.TypingEvent(4L, 1L));
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        require(rejected, "Request factory accepted an event type");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
