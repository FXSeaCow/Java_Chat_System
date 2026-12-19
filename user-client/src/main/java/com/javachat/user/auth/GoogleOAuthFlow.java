package com.javachat.user.auth;

import com.javachat.shared.json.Json;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.io.IOException;
import java.io.Reader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** OAuth 2.0 Authorization Code + PKCE flow for a Google Desktop client. */
public final class GoogleOAuthFlow {
    private GoogleOAuthFlow() { }

    public static String authorize() throws Exception {
        OAuthClient client = oauthClient();
        String clientId = client.id();
        if (clientId.isBlank()) throw new IllegalStateException(
                "Chưa cấu hình google.oauth.client_id trong config.properties.");
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))
            throw new IllegalStateException("Máy tính không hỗ trợ mở trình duyệt.");

        String state = randomUrlSafe(24);
        String verifier = randomUrlSafe(48);
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        HttpServer callback = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        CompletableFuture<String> code = new CompletableFuture<>();
        callback.createContext("/oauth2/callback", exchange -> {
            Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
            boolean valid = state.equals(query.get("state"));
            String value = query.get("code");
            String message = valid && value != null
                    ? "Đăng nhập Google thành công. Bạn có thể đóng trang này và quay lại E-Chat."
                    : "Không thể đăng nhập Google. Hãy quay lại E-Chat và thử lại.";
            byte[] response = ("<!doctype html><meta charset=utf-8><title>E-Chat</title><p>" + message + "</p>")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(valid && value != null ? 200 : 400, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
            if (!valid) code.completeExceptionally(new IllegalArgumentException("OAuth state không hợp lệ."));
            else if (value == null) code.completeExceptionally(new IllegalArgumentException(
                    query.getOrDefault("error", "Google login was cancelled.")));
            else code.complete(value);
        });
        callback.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
        callback.start();
        String redirect = "http://127.0.0.1:" + callback.getAddress().getPort() + "/oauth2/callback";
        try {
            URI authorization = URI.create("https://accounts.google.com/o/oauth2/v2/auth?"
                    + form(Map.of("client_id", clientId, "redirect_uri", redirect,
                    "response_type", "code", "scope", "openid email profile", "state", state,
                    "code_challenge", challenge, "code_challenge_method", "S256", "prompt", "select_account")));
            Desktop.getDesktop().browse(authorization);
            String authorizationCode = code.get(3, TimeUnit.MINUTES);
            var tokenParameters = new java.util.LinkedHashMap<String, String>();
            tokenParameters.put("client_id", clientId);
            if (!client.secret().isBlank()) tokenParameters.put("client_secret", client.secret());
            tokenParameters.put("code", authorizationCode);
            tokenParameters.put("code_verifier", verifier);
            tokenParameters.put("redirect_uri", redirect);
            tokenParameters.put("grant_type", "authorization_code");
            String body = form(tokenParameters);
            HttpResponse<String> token = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build().send(
                    HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/token"))
                            .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/x-www-form-urlencoded")
                            .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (token.statusCode() != 200) {
                String detail = "HTTP " + token.statusCode();
                try {
                    Map<String, Object> error = Json.object(Json.parse(token.body()));
                    Object codeValue = error.get("error");
                    Object description = error.get("error_description");
                    if (codeValue instanceof String text && !text.isBlank()) detail = text;
                    if (description instanceof String text && !text.isBlank()) detail += ": " + text;
                } catch (RuntimeException ignored) { }
                throw new IOException("Google từ chối đổi mã đăng nhập (" + detail + ").");
            }
            Object value = Json.object(Json.parse(token.body())).get("id_token");
            if (!(value instanceof String idToken) || idToken.isBlank())
                throw new IOException("Google không trả về ID token.");
            return idToken;
        } finally {
            callback.stop(0);
        }
    }

    private static OAuthClient oauthClient() throws IOException {
        Properties settings = new Properties();
        Path path = Path.of(System.getenv().getOrDefault("JAVA_CHAT_CONFIG", "config.properties"));
        if (Files.exists(path)) try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            settings.load(reader);
        }
        return new OAuthClient(settings.getProperty("google.oauth.client_id", "").strip(),
                settings.getProperty("google.oauth.client_secret", "").strip());
    }

    private record OAuthClient(String id, String secret) { }

    private static String randomUrlSafe(int bytes) {
        byte[] value = new byte[bytes]; new SecureRandom().nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static String form(Map<String, String> values) {
        return values.entrySet().stream().map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                .collect(java.util.stream.Collectors.joining("&"));
    }

    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    private static Map<String, String> query(String raw) {
        var result = new java.util.HashMap<String, String>();
        if (raw != null) for (String part : raw.split("&")) {
            String[] pair = part.split("=", 2);
            result.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                    pair.length == 2 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "");
        }
        return result;
    }
}
