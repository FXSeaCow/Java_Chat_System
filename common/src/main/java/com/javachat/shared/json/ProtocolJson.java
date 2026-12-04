package com.javachat.shared.json;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import com.javachat.shared.dto.ProtocolMessage;
import com.javachat.shared.protocol.MessageType;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JSON codec for the socket protocol, including ISO-8601 Java time values. */
public final class ProtocolJson {
    private static final Gson GSON = new GsonBuilder()
            .serializeNulls()
            .registerTypeAdapter(Instant.class, stringAdapter(Instant::parse, Instant::toString))
            .registerTypeAdapter(LocalDate.class, stringAdapter(LocalDate::parse, LocalDate::toString))
            .create();

    private ProtocolJson() { }

    public static ProtocolMessage<JsonElement> decode(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        String version = required(root, "version");
        MessageType type = MessageType.valueOf(required(root, "type"));
        UUID requestId = root.has("requestId") && !root.get("requestId").isJsonNull()
                ? UUID.fromString(root.get("requestId").getAsString()) : null;
        Instant timestamp = Instant.parse(required(root, "timestamp"));
        String authToken = root.has("authToken") && !root.get("authToken").isJsonNull()
                ? root.get("authToken").getAsString() : null;
        if (!root.has("payload")) throw new IllegalArgumentException("Missing payload");
        return new ProtocolMessage<>(version, type, requestId, timestamp, authToken, root.get("payload"));
    }

    public static <T> T payload(JsonElement element, Class<T> type) {
        if (element == null || element.isJsonNull() || !element.isJsonObject())
            throw new IllegalArgumentException("Payload must be an object");
        return GSON.fromJson(element, type);
    }

    public static String encode(ProtocolMessage<?> message) {
        return GSON.toJson(message);
    }

    public static JsonElement tree(Object value) {
        return GSON.toJsonTree(value);
    }

    private static String required(JsonObject object, String key) {
        if (!object.has(key) || object.get(key).isJsonNull()
                || !object.get(key).isJsonPrimitive() || !object.get(key).getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Missing or invalid " + key);
        return object.get(key).getAsString();
    }

    private static <T> TypeAdapter<T> stringAdapter(java.util.function.Function<String, T> parse,
                                                     java.util.function.Function<T, String> format) {
        return new TypeAdapter<>() {
            @Override public void write(JsonWriter out, T value) throws IOException {
                if (value == null) out.nullValue(); else out.value(format.apply(value));
            }
            @Override public T read(JsonReader in) throws IOException {
                if (in.peek() == com.google.gson.stream.JsonToken.NULL) {
                    in.nextNull();
                    return null;
                }
                return parse.apply(in.nextString());
            }
        };
    }
}
