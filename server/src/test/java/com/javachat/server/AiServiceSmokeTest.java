package com.javachat.server;

import com.javachat.server.database.DatabaseConfig;
import com.javachat.shared.dto.AiDtos;
import com.javachat.shared.json.Json;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

/** Run directly; checks the provider wire format without an API key or database. */
public final class AiServiceSmokeTest {
    private AiServiceSmokeTest() { }

    public static void main(String[] args) throws Exception {
        HttpServer provider = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        AtomicInteger calls = new AtomicInteger();
        provider.createContext("/v1/chat/completions", exchange -> {
            int call = calls.incrementAndGet();
            require("Bearer test-key".equals(exchange.getRequestHeaders().getFirst("Authorization")),
                    "API key header missing");
            Map<String, Object> body = Json.object(Json.parse(new String(
                    exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            require("test-model".equals(body.get("model")), "Model missing");
            List<Object> messages = Json.array(body.get("messages"));
            require(messages.size() == 2, "Expected instruction and user message");
            require("system".equals(Json.object(messages.get(0)).get("role")), "System role missing");
            require("user".equals(Json.object(messages.get(1)).get("role")), "User role missing");
            if (call == 2) {
                require(Json.object(messages.getFirst()).get("content").toString().contains("Tóm tắt"),
                        "Missing summary instruction");
                require("[1] test".equals(Json.object(messages.getLast()).get("content")), "Wrong history");
            }
            String reply = call <= 2
                    ? "{\"choices\":[{\"message\":{\"content\":\"  Xin chào!  \"}}],"
                    + "\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":3}}"
                    : "{\"error\":{\"message\":\"secret provider detail\"}}";
            byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(call <= 2 ? 200 : 429, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        provider.start();
        try {
            Properties settings = new Properties();
            settings.setProperty("ai.api_url", "http://127.0.0.1:" + provider.getAddress().getPort()
                    + "/v1/chat/completions");
            settings.setProperty("ai.api_key", "test-key");
            settings.setProperty("ai.model", "test-model");
            AiService service = new AiService(new DatabaseConfig("unused", "unused", "unused"), settings);
            AiService.Completion answer = service.complete(AiDtos.Action.REWRITE, "xin chao");
            require("Xin chào!".equals(answer.text()) && answer.inputTokens() == 12
                    && answer.outputTokens() == 3, "Provider response was parsed incorrectly");
            service.complete(AiDtos.Action.SUMMARIZE, "[1] test");
            try {
                service.complete(AiDtos.Action.SUGGEST, "hello");
                throw new AssertionError("Provider error was accepted");
            } catch (IOException expected) {
                require(!expected.getMessage().contains("secret provider detail"), "Provider error leaked");
            }
            System.out.println("AI provider smoke test passed");
        } finally {
            provider.stop(0);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
