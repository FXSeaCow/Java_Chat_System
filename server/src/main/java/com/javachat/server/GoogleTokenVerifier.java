package com.javachat.server;

import com.javachat.shared.json.Json;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/** Validates Google ID tokens with Google's HTTPS token-info service. */
final class GoogleTokenVerifier {
    private final String clientId;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();

    GoogleTokenVerifier(String clientId) {
        this.clientId = clientId == null ? "" : clientId.strip();
    }

    Identity verify(String idToken) throws IOException {
        if (clientId.isBlank()) throw new Unavailable("Google login is not configured on the server.");
        if (idToken == null || idToken.isBlank() || idToken.length() > 10_000)
            throw new Rejected("Invalid Google credential.");
        URI uri = URI.create("https://oauth2.googleapis.com/tokeninfo?id_token="
                + URLEncoder.encode(idToken, StandardCharsets.UTF_8));
        HttpResponse<String> response;
        try {
            response = http.send(HttpRequest.newBuilder(uri)
                            .timeout(Duration.ofSeconds(8)).header("Accept", "application/json").GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("Google token verification was interrupted.", error);
        }
        if (response.statusCode() != 200) throw new Rejected("Google credential is invalid or expired.");
        Map<String, Object> claims = Json.object(Json.parse(response.body()));
        String audience = text(claims, "aud");
        String issuer = text(claims, "iss");
        String email = text(claims, "email");
        String verified = text(claims, "email_verified");
        long expires;
        try { expires = Long.parseLong(text(claims, "exp")); }
        catch (NumberFormatException error) { throw new Rejected("Invalid Google credential."); }
        if (!clientId.equals(audience)
                || !("accounts.google.com".equals(issuer) || "https://accounts.google.com".equals(issuer))
                || !"true".equalsIgnoreCase(verified) || expires <= Instant.now().getEpochSecond())
            throw new Rejected("Google credential could not be verified.");
        String name = claims.get("name") instanceof String value && !value.isBlank() ? value : email;
        String picture = claims.get("picture") instanceof String value ? value : null;
        return new Identity(text(claims, "sub"), email, name, picture);
    }

    private static String text(Map<String, Object> claims, String name) {
        Object value = claims.get(name);
        if (!(value instanceof String text) || text.isBlank()) throw new Rejected("Missing Google claim: " + name);
        return text;
    }

    record Identity(String subject, String email, String displayName, String avatarUrl) { }
    static final class Rejected extends IllegalArgumentException { Rejected(String message) { super(message); } }
    static final class Unavailable extends IllegalStateException { Unavailable(String message) { super(message); } }
}
