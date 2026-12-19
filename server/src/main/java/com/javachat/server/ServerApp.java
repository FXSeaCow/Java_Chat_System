package com.javachat.server;

import com.javachat.server.database.ChatRepository;
import com.javachat.server.database.AccountRepository;
import com.javachat.server.database.AdminRepository;
import com.javachat.server.database.DatabaseConfig;
import com.javachat.server.net.TcpServer;
import com.javachat.server.net.ServerMessageRouter;
import com.javachat.server.net.ReadEventBridge;
import com.javachat.shared.dto.AiDtos;
import com.javachat.shared.dto.ChatDtos;
import com.javachat.shared.json.Json;
import com.javachat.shared.protocol.MessageType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.server.servlet.ConfigurableServletWebServerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.Reader;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Spring Boot HTTP API with the existing loopback TCP chat protocol. */
@SpringBootApplication
@RestController
public class ServerApp implements DisposableBean {
    private static final PresenceTracker PRESENCE = new PresenceTracker();
    private static volatile TcpServer TCP_SERVER;
    private final InetAddress address;
    private final int port;
    private final int tcpPort;
    private final DatabaseConfig databaseConfig;
    private final AccountRepository accounts;
    private final RegistrationOtp registrationOtp;
    private final RegistrationOtp resetOtp;
    private final AiService ai;
    private final GoogleTokenVerifier googleTokens;
    private ReadEventBridge readEvents;
    private ScheduledExecutorService presenceSweep;

    public static void main(String[] args) {
        SpringApplication.run(ServerApp.class, args);
    }

    public ServerApp() throws IOException {
        Properties settings = new Properties();
        Path path = Path.of(System.getenv().getOrDefault("JAVA_CHAT_CONFIG", "config.properties"));
        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                settings.load(reader);
            }
        }
        String host = settings.getProperty("server.host", "127.0.0.1").trim();
        port = Integer.parseInt(System.getenv().getOrDefault(
                "JAVA_CHAT_SERVER_PORT", settings.getProperty("server.port", "8080")).trim());
        address = InetAddress.getByName(host);
        if (!address.isLoopbackAddress()) {
            throw new IllegalArgumentException("Desktop API must bind to loopback");
        }
        databaseConfig = DatabaseConfig.load();
        accounts = new AccountRepository(databaseConfig);
        var mail = new SmtpMailSender(settings);
        registrationOtp = new RegistrationOtp(mail);
        resetOtp = new RegistrationOtp(mail);
        ai = new AiService(databaseConfig, settings);
        googleTokens = new GoogleTokenVerifier(settings.getProperty("google.oauth.client_id", ""));
        tcpPort = Integer.parseInt(System.getenv().getOrDefault(
                "JAVA_CHAT_TCP_PORT", settings.getProperty("server.tcp.port", "9090")).trim());
    }

    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    public WebServerFactoryCustomizer<ConfigurableServletWebServerFactory> loopbackWebServer() {
        return factory -> {
            factory.setAddress(address);
            factory.setPort(port);
        };
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startRealtime() throws IOException {
        if (TCP_SERVER != null) return;
        TcpServer tcpServer = new TcpServer(address, tcpPort, new TcpServer.Authentication() {
            @Override
            public AccountRepository.LoginResult login(String login, String password,
                                                       String ipAddress, String deviceInfo) throws SQLException {
                AccountRepository.LoginResult result = accounts.login(login, password, ipAddress, deviceInfo);
                PRESENCE.online(result.userId(), result.token());
                return result;
            }

            @Override
            public long authenticatedUser(String token) throws SQLException {
                long userId = accounts.authenticatedUser(token);
                if (userId >= 0) PRESENCE.online(userId, token);
                return userId;
            }

            @Override
            public void logout(String token, long userId) throws SQLException {
                accounts.logout(token, userId);
                PRESENCE.offline(token);
            }

            @Override
            public void disconnected(String token) {
                PRESENCE.offline(token);
            }
        });
        TCP_SERVER = tcpServer;
        tcpServer.setRequestHandler(new ServerMessageRouter(databaseConfig, tcpServer, PRESENCE::onlineUserIds, ai));
        readEvents = new ReadEventBridge(databaseConfig, tcpServer);
        PRESENCE.setListener((userId, status) -> {
            try {
                Set<Long> friends = Set.copyOf(new ChatRepository(databaseConfig, userId)
                        .onlineFriendIds(PRESENCE.onlineUserIds()));
                tcpServer.publishPresence(userId, status, friends);
            } catch (SQLException error) {
                System.err.println("Presence broadcast failed SQLSTATE " + error.getSQLState());
            }
        });
        presenceSweep = Executors.newSingleThreadScheduledExecutor(runnable ->
                Thread.ofVirtual().name("chat-presence-sweep").unstarted(runnable));
        presenceSweep.scheduleAtFixedRate(PRESENCE::onlineUserIds, 15, 15, TimeUnit.SECONDS);
        System.out.println("E-Chat API listening at http://" + address.getHostAddress() + ":" + port);
        System.out.println("E-Chat TCP listening at " + address.getHostAddress() + ":" + tcpServer.port());
    }

    @Override
    public void destroy() {
        if (presenceSweep != null) presenceSweep.shutdownNow();
        if (readEvents != null) readEvents.close();
        TcpServer tcpServer = TCP_SERVER;
        TCP_SERVER = null;
        if (tcpServer != null) {
            try {
                tcpServer.close();
            } catch (IOException error) {
                System.err.println("TCP shutdown failed: " + error.getMessage());
            }
        }
    }

    @RequestMapping("/api/**")
    public void handle(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            String path = request.getRequestURI();
            String method = request.getMethod();
            if ("GET".equals(method) && ("/api/snapshot".equals(path) || "/api/snapshot/direct".equals(path))) {
                long userId = authenticatedUser(request, response, accounts);
                if (userId < 0) return;
                ChatRepository repository = new ChatRepository(databaseConfig, userId);
                Map<String, Object> snapshot = repository.snapshot(path.endsWith("/direct"));
                snapshot.put("onlineFriendIds", repository.onlineFriendIds(PRESENCE.onlineUserIds()));
                respond(response, 200, snapshot);
                return;
            }
            if ("GET".equals(method) && "/api/messages/history".equals(path)) {
                long userId = authenticatedUser(request, response, accounts);
                if (userId < 0) return;
                long conversationId = queryNumber(request, "conversationId", true);
                Long beforeId = queryNumber(request, "beforeId", false);
                Long requestedLimit = queryNumber(request, "limit", false);
                if (requestedLimit != null && (requestedLimit < 1 || requestedLimit > 100))
                    throw new IllegalArgumentException("History limit must be between 1 and 100");
                int limit = requestedLimit == null ? 30 : requestedLimit.intValue();
                respond(response, 200, new ChatRepository(databaseConfig, userId)
                        .messageHistory(conversationId, beforeId, limit));
                return;
            }
            if ("GET".equals(method) && "/api/presence".equals(path)) {
                long userId = authenticatedUser(request, response, accounts);
                if (userId < 0) return;
                respond(response, 200, Map.of("onlineFriendIds",
                        new ChatRepository(databaseConfig, userId).onlineFriendIds(PRESENCE.onlineUserIds())));
                return;
            }
            if ("GET".equals(method) && "/api/admin/snapshot".equals(path)) {
                long adminId = authenticatedAdmin(request, response, accounts);
                if (adminId < 0) return;
                respond(response, 200, new AdminRepository(databaseConfig).snapshot());
                return;
            }
            if (!"POST".equals(method)) {
                respond(response, 404, Map.of("error", "Unknown API endpoint"));
                return;
            }
            byte[] bytes = request.getInputStream().readNBytes(1_000_001);
            if (bytes.length > 1_000_000) {
                respond(response, 413, Map.of("error", "Request too large"));
                return;
            }
            Map<String, Object> body = Json.object(Json.parse(new String(bytes, StandardCharsets.UTF_8)));
            if ("/api/app-launch".equals(path)) {
                accounts.recordAppLaunch(java.util.UUID.fromString(string(body, "launchId")), openedAt(body));
                respond(response, 200, Map.of("ok", true));
                return;
            }
            if ("/api/auth/register/send-otp".equals(path)) {
                try {
                    registrationOtp.send(string(body, "email"), "Mã xác minh đăng ký E-Chat");
                } catch (IOException error) {
                    System.err.println("Registration email: " + error.getMessage());
                    respond(response, 503, Map.of("error", "Chưa thể gửi mã OTP. Vui lòng thử lại."));
                    return;
                }
                respond(response, 200, Map.of("ok", true));
                return;
            }
            if ("/api/auth/reset-password/send-otp".equals(path) || "/api/auth/reset-password".equals(path)) {
                String email = string(body, "email");
                try {
                    if (path.endsWith("/send-otp")) {
                        resetOtp.send(email, "Mã xác minh đặt lại mật khẩu E-Chat");
                    } else {
                        resetOtp.verify(email, string(body, "otp"));
                        accounts.resetPassword(email, password -> resetOtp.sendEmail(email,
                                "Mật khẩu mới của bạn trên E-Chat",
                                "Mật khẩu tạm thời: " + password + "\nMã có hiệu lực trong 30 phút. "
                                        + "Hãy đăng nhập bằng mật khẩu này, sau đó đổi lại mật khẩu."));
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    respond(response, 503, Map.of("error", "Chưa thể gửi email. Vui lòng thử lại."));
                    return;
                } catch (IOException error) {
                    System.err.println("Password reset email: " + error.getMessage());
                    respond(response, 503, Map.of("error", "Chưa thể gửi email. Vui lòng thử lại."));
                    return;
                }
                respond(response, 200, Map.of("ok", true));
                return;
            }
            if ("/api/auth/register".equals(path)) {
                String email = string(body, "email");
                String name = string(body, "displayName");
                String password = string(body, "password");
                registrationOtp.verify(email, string(body, "otp"));
                respond(response, 201, Map.of("userId", accounts.register(
                        name, email, password)));
                return;
            }
            if ("/api/auth/login".equals(path)) {
                AccountRepository.LoginResult login = accounts.login(
                        string(body, "login"), string(body, "password"),
                        request.getRemoteAddr(),
                        request.getHeader("User-Agent"));
                PRESENCE.online(login.userId(), login.token());
                respond(response, 200, Map.of("token", login.token(), "userId", login.userId(),
                        "onlineFriendIds", new ChatRepository(databaseConfig, login.userId())
                                .onlineFriendIds(PRESENCE.onlineUserIds())));
                return;
            }
            if ("/api/auth/google".equals(path)) {
                GoogleTokenVerifier.Identity identity = googleTokens.verify(string(body, "idToken"));
                AccountRepository.LoginResult login = accounts.loginWithGoogle(identity.subject(),
                        identity.email(), identity.displayName(), identity.avatarUrl(),
                        request.getRemoteAddr(), request.getHeader("User-Agent"));
                PRESENCE.online(login.userId(), login.token());
                respond(response, 200, Map.of("token", login.token(), "userId", login.userId(),
                        "onlineFriendIds", new ChatRepository(databaseConfig, login.userId())
                                .onlineFriendIds(PRESENCE.onlineUserIds())));
                return;
            }
            if ("/api/admin/auth/login".equals(path)) {
                AccountRepository.LoginResult login = accounts.loginAdmin(
                        string(body, "login"), string(body, "password"),
                        request.getRemoteAddr(),
                        request.getHeader("User-Agent"));
                respond(response, 200, Map.of("token", login.token(), "userId", login.userId()));
                return;
            }
            if (path.startsWith("/api/admin/")) {
                long adminId = authenticatedAdmin(request, response, accounts);
                if (adminId < 0) return;
                if ("/api/admin/auth/logout".equals(path)) {
                    accounts.logout(bearerToken(request), adminId);
                    respond(response, 200, Map.of("ok", true));
                    return;
                }
                if ("/api/admin/reports/confirm-and-block".equals(path)) {
                    long userId = new AdminRepository(databaseConfig)
                            .confirmReportAndBlock(number(body, "reportId"), adminId);
                    PRESENCE.offlineUser(userId);
                    respond(response, 200, Map.of("ok", true));
                    return;
                }
                if ("/api/admin/reports/status".equals(path)) {
                    new AdminRepository(databaseConfig).updateReport(
                            number(body, "reportId"), adminId, string(body, "status"));
                    respond(response, 200, Map.of("ok", true));
                    return;
                }
                if ("/api/admin/users/status".equals(path)) {
                    long userId = number(body, "userId");
                    String status = string(body, "status");
                    new AdminRepository(databaseConfig).updateUserStatus(userId, status);
                    if ("BLOCKED".equals(status)) PRESENCE.offlineUser(userId);
                    respond(response, 200, Map.of("ok", true));
                    return;
                }
                if ("/api/admin/users/login-history".equals(path)) {
                    respond(response, 200, Map.of("loginHistory",
                            new AdminRepository(databaseConfig).userLoginHistory(number(body, "userId"))));
                    return;
                }
                if ("/api/admin/activity/range".equals(path)) {
                    java.time.OffsetDateTime start;
                    java.time.OffsetDateTime end;
                    try {
                        start = java.time.OffsetDateTime.parse(string(body, "start"));
                        end = java.time.OffsetDateTime.parse(string(body, "end"));
                    } catch (java.time.format.DateTimeParseException error) {
                        throw new IllegalArgumentException("Khoảng thời gian không hợp lệ.");
                    }
                    respond(response, 200, Map.of("activeUsers",
                            new AdminRepository(databaseConfig).activityInRange(start, end)));
                    return;
                }
                if ("/api/admin/users/create".equals(path)) {
                    long createdId = new AdminRepository(databaseConfig).createUser(
                            string(body, "displayName"), string(body, "username"),
                            string(body, "email"), string(body, "password"), optionalText(body, "address"),
                            optionalText(body, "birthDate"), optionalText(body, "gender"));
                    respond(response, 201, Map.of("userId", createdId));
                    return;
                }
                if ("/api/admin/users/update".equals(path)) {
                    long userId = number(body, "userId");
                    String password = optionalText(body, "password");
                    new AdminRepository(databaseConfig).updateUser(userId, string(body, "displayName"),
                            string(body, "username"), string(body, "email"), password,
                            optionalText(body, "address"), optionalText(body, "birthDate"), optionalText(body, "gender"));
                    if (password != null) PRESENCE.offlineUser(userId);
                    respond(response, 200, Map.of("ok", true));
                    return;
                }
                if ("/api/admin/users/reset-password".equals(path)) {
                    long userId = number(body, "userId");
                    try {
                        new AdminRepository(databaseConfig).resetPassword(userId, (email, password) ->
                                resetOtp.sendEmail(email, "Mật khẩu mới của bạn trên E-Chat",
                                        "Quản trị viên đã khởi tạo lại mật khẩu cho tài khoản của bạn.\n"
                                                + "Mật khẩu mới: " + password + "\n"
                                                + "Hãy đăng nhập bằng mật khẩu này, sau đó đổi lại mật khẩu."));
                    } catch (InterruptedException error) {
                        Thread.currentThread().interrupt();
                        respond(response, 503, Map.of("error", "Chưa thể gửi email. Vui lòng thử lại."));
                        return;
                    } catch (IOException error) {
                        System.err.println("Admin password reset email: " + error.getMessage());
                        respond(response, 503, Map.of("error", "Chưa thể gửi email. Mật khẩu chưa bị thay đổi."));
                        return;
                    }
                    PRESENCE.offlineUser(userId);
                    respond(response, 200, Map.of("ok", true));
                    return;
                }
                if ("/api/admin/users/delete".equals(path)) {
                    long userId = number(body, "userId");
                    new AdminRepository(databaseConfig).deleteUser(userId);
                    PRESENCE.offlineUser(userId);
                    respond(response, 200, Map.of("ok", true));
                    return;
                }
                respond(response, 404, Map.of("error", "Unknown API endpoint"));
                return;
            }
            long userId = authenticatedUser(request, response, accounts);
            if (userId < 0) return;
            if ("/api/auth/logout".equals(path)) {
                accounts.logout(bearerToken(request), userId);
                PRESENCE.offline(bearerToken(request));
                respond(response, 200, Map.of("ok", true));
                return;
            }
            if ("/api/auth/app-open".equals(path)) {
                accounts.recordAppOpen(userId, java.util.UUID.fromString(string(body, "launchId")), openedAt(body));
                respond(response, 200, Map.of("ok", true));
                return;
            }
            if ("/api/auth/change-password".equals(path)) {
                accounts.changePassword(userId, string(body, "currentPassword"),
                        string(body, "newPassword"));
                respond(response, 200, Map.of("ok", true));
                return;
            }
            ChatRepository repository = new ChatRepository(databaseConfig, userId);
            switch (path) {
                case "/api/ai/chat" -> {
                    AiDtos.Action action;
                    try {
                        action = AiDtos.Action.valueOf(string(body, "action"));
                    } catch (IllegalArgumentException error) {
                        throw new IllegalArgumentException("Invalid AI action");
                    }
                    AiDtos.ChatResponse result = ai.generate(userId, new AiDtos.ChatRequest(
                            number(body, "conversationId"), string(body, "prompt"), action));
                    respond(response, 200, Map.of("requestId", result.requestId(),
                            "response", result.response(), "model", result.model(),
                            "inputTokens", result.inputTokens(), "outputTokens", result.outputTokens()));
                }
                case "/api/encryption/identity" -> {
                    repository.registerEncryptionIdentity(string(body, "publicKey"));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/encryption/group/state" -> respond(response, 200,
                        repository.groupKeyState(number(body, "conversationId")));
                case "/api/encryption/group/initial-recipients" -> respond(response, 200,
                        Map.of("keyVersion", 0, "recipients", repository.initialGroupKeyRecipients(
                                Json.array(body.get("memberIds")).stream()
                                        .map(value -> ((Number) value).longValue()).toList())));
                case "/api/encryption/group/recipients" -> respond(response, 200,
                        repository.groupKeyRecipients(number(body, "conversationId"),
                                body.get("addedUserId") == null ? null : number(body, "addedUserId")));
                case "/api/encryption/group/initialize" -> {
                    repository.initializeGroupKey(number(body, "conversationId"), keyRotation(body));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/profile/update" -> {
                    repository.updateProfile(string(body, "displayName"), optionalText(body, "avatarUrl"),
                            optionalText(body, "address"), optionalText(body, "dateOfBirth"),
                            optionalText(body, "gender"));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/conversations/direct" -> {
                    long id = repository.openDirect(number(body, "userId"));
                    respond(response, 200, Map.of("id", id));
                }
                case "/api/reports/spam" -> {
                    repository.reportSpam(number(body, "messageId"), optionalText(body, "details"));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/conversations/clear-history" -> {
                    repository.clearHistory(number(body, "conversationId"));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/conversations/read" -> {
                    var read = repository.markConversationRead(number(body, "conversationId"),
                            number(body, "messageId"));
                    if (read.changed() && TCP_SERVER != null)
                        TCP_SERVER.publishEvent(MessageType.MESSAGE_READ_EVENT,
                                new ChatDtos.ConversationReadEvent(read.conversationId(), read.userId(),
                                        read.messageId(), read.lastReadAt(), read.unreadCount()),
                                read.recipients());
                    respond(response, 200, Map.of("conversationId", read.conversationId(),
                            "userId", read.userId(), "messageId", read.messageId(),
                            "lastReadAt", read.lastReadAt().toString(),
                            "unreadCount", read.unreadCount()));
                }
                case "/api/messages/hide" -> {
                    repository.hideMessages(number(body, "conversationId"), messageIds(body));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/messages/recall" -> {
                    long conversationId = number(body, "conversationId");
                    List<Long> ids = messageIds(body);
                    Set<Long> recipients = repository.recallMessages(conversationId, ids);
                    if (TCP_SERVER != null) TCP_SERVER.publishEvent(MessageType.MESSAGE_DELETED_EVENT,
                            Map.of("conversationId", conversationId, "messageIds", ids), recipients);
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/messages" -> {
                    long conversationId = number(body, "conversationId");
                    var sent = repository.sendMessage(conversationId,
                            optionalNumber(body, "replyToId"), string(body, "content"), optionalRequestId(body),
                            optionalNumber(body, "groupKeyVersion"), optionalText(body, "encryptionNonce"));
                    var payload = Map.of("id", sent.message().get("id"), "message", sent.message());
                    if (TCP_SERVER != null && !sent.recipients().isEmpty())
                        TCP_SERVER.publishMessage(sent.event(), sent.recipients());
                    respond(response, 200, payload);
                }
                case "/api/friend-requests" -> {
                    long addresseeId = number(body, "addresseeId");
                    repository.requestFriend(addresseeId);
                    if (TCP_SERVER != null) TCP_SERVER.publishEvent(MessageType.FRIEND_REQUEST_RECEIVED_EVENT,
                            Map.of("requesterId", userId), Set.of(addresseeId));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/friends/remove" -> {
                    long otherUserId = number(body, "userId");
                    repository.removeFriend(otherUserId);
                    if (TCP_SERVER != null) TCP_SERVER.publishEvent(MessageType.FRIEND_REQUEST_UPDATED_EVENT,
                            Map.of("userId", userId, "status", "REMOVED"), Set.of(userId, otherUserId));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/friends/block" -> {
                    long otherUserId = number(body, "userId");
                    repository.blockUser(otherUserId);
                    if (TCP_SERVER != null) TCP_SERVER.publishEvent(MessageType.FRIEND_REQUEST_UPDATED_EVENT,
                            Map.of("userId", userId, "status", "BLOCKED"), Set.of(userId, otherUserId));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/friends/unblock" -> {
                    long otherUserId = number(body, "userId");
                    repository.unblockUser(otherUserId);
                    if (TCP_SERVER != null) TCP_SERVER.publishEvent(MessageType.FRIEND_REQUEST_UPDATED_EVENT,
                            Map.of("userId", userId, "status", "UNBLOCKED"), Set.of(userId, otherUserId));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/friend-requests/respond" -> {
                    long friendshipId = number(body, "friendshipId");
                    boolean accepted = Boolean.TRUE.equals(body.get("accept"));
                    long requesterId = repository.respondFriend(friendshipId, accepted);
                    if (TCP_SERVER != null) TCP_SERVER.publishEvent(MessageType.FRIEND_REQUEST_UPDATED_EVENT,
                            Map.of("friendshipId", friendshipId, "status", accepted ? "ACCEPTED" : "REJECTED"),
                            Set.of(requesterId));
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/groups" -> {
                    var members = Json.array(body.get("memberIds")).stream()
                            .map(value -> ((Number) value).longValue()).toList();
                    var group = repository.createGroup(string(body, "name"), string(body, "description"),
                            members, optionalRequestId(body), keyRotation(body));
                    var recipients = new java.util.HashSet<>(members);
                    recipients.remove(userId);
                    if (TCP_SERVER != null && group.created()) TCP_SERVER.publish(MessageType.GROUP_CREATED_EVENT,
                            Map.of("conversationId", group.id()), recipients);
                    respond(response, 200, Map.of("id", group.id()));
                }
                case "/api/groups/update", "/api/groups/avatar", "/api/groups/nickname", "/api/groups/role" -> {
                    long id = number(body, "conversationId");
                    var recipients = switch (path) {
                        case "/api/groups/avatar" -> repository.updateGroup(id, null, null, string(body, "avatarUrl"));
                        case "/api/groups/nickname" -> repository.setNickname(id, number(body, "userId"), string(body, "nickname"));
                        case "/api/groups/role" -> repository.changeGroupRole(id, number(body, "userId"), string(body, "role"));
                        default -> repository.updateGroup(id, string(body, "name"),
                                body.containsKey("description") ? string(body, "description") : null, null);
                    };
                    if (TCP_SERVER != null) TCP_SERVER.publish(MessageType.GROUP_UPDATED_EVENT,
                            Map.of("conversationId", id), recipients);
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/groups/remove-member" -> {
                    long conversationId = number(body, "conversationId");
                    long memberId = number(body, "userId");
                    boolean silent = Boolean.TRUE.equals(body.get("silent"));
                    var change = repository.removeGroupMember(conversationId, memberId, keyRotation(body), silent);
                    if (TCP_SERVER != null) TCP_SERVER.publishMemberRemoval(conversationId, memberId,
                            memberId == userId, silent, change);
                    respond(response, 200, Map.of("ok", true));
                }
                case "/api/groups/add-member" -> {
                    long conversationId = number(body, "conversationId");
                    long memberId = number(body, "userId");
                    var change = repository.addGroupMember(conversationId, memberId, keyRotation(body));
                    if (TCP_SERVER != null) TCP_SERVER.publish(MessageType.GROUP_MEMBER_ADDED_EVENT,
                            Map.of("conversationId", conversationId, "userId", memberId,
                                    "groupName", change.groupName()), change.recipients());
                    respond(response, 200, Map.of("ok", true));
                }
                default -> respond(response, 404, Map.of("error", "Unknown API endpoint"));
            }
        } catch (AiService.AiUnavailable error) {
            respond(response, 503, Map.of("error", error.getMessage()));
        } catch (GoogleTokenVerifier.Unavailable error) {
            respond(response, 503, Map.of("error", error.getMessage()));
        } catch (GoogleTokenVerifier.Rejected error) {
            respond(response, 401, Map.of("error", error.getMessage()));
        } catch (RegistrationOtp.Rejected error) {
            respond(response, error.status, Map.of("error", error.getMessage()));
        } catch (AccountRepository.AuthenticationException error) {
            respond(response, 401, Map.of("error", error.getMessage()));
        } catch (IllegalArgumentException error) {
            respond(response, 400, Map.of("error", error.getMessage()));
        } catch (SQLException error) {
            System.err.println("Database error SQLSTATE " + error.getSQLState());
            boolean duplicate = "23505".equals(error.getSQLState());
            String message = duplicate && "/api/friend-requests".equals(request.getRequestURI())
                    ? "Đã là bạn bè hoặc có lời mời kết bạn đang chờ."
                    : duplicate ? "Email hoặc tên đăng nhập đã được sử dụng." : "Database operation failed";
            respond(response, duplicate ? 409 : 500, Map.of("error", message));
        } catch (RuntimeException error) {
            System.err.println("API error: " + error.getClass().getSimpleName());
            respond(response, 500, Map.of("error", "Server operation failed"));
        }
    }

    private static long authenticatedUser(HttpServletRequest request, HttpServletResponse response,
                                          AccountRepository accounts)
            throws IOException, SQLException {
        String token = bearerToken(request);
        long userId = token == null ? -1 : accounts.authenticatedUser(token);
        if (userId >= 0) PRESENCE.online(userId, token);
        if (userId < 0) respond(response, 401, Map.of("error", "Phiên đăng nhập không hợp lệ hoặc đã hết hạn."));
        return userId;
    }

    private static long authenticatedAdmin(HttpServletRequest request, HttpServletResponse response,
                                           AccountRepository accounts)
            throws IOException, SQLException {
        String token = bearerToken(request);
        long adminId = token == null ? -1 : accounts.authenticatedAdmin(token);
        if (adminId < 0) respond(response, 401, Map.of("error", "Cần đăng nhập bằng tài khoản quản trị."));
        return adminId;
    }

    private static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        return header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
    }

    private static Long queryNumber(HttpServletRequest request, String key, boolean required) {
        String query = request.getQueryString();
        if (query != null) for (String parameter : query.split("&")) {
            String[] pair = parameter.split("=", 2);
            if (pair[0].equals(key)) {
                if (pair.length != 2) break;
                try {
                    return Long.parseLong(pair[1]);
                } catch (NumberFormatException error) {
                    throw new IllegalArgumentException("Invalid query number: " + key);
                }
            }
        }
        if (required) throw new IllegalArgumentException("Missing query number: " + key);
        return null;
    }

    private static ChatRepository.KeyRotation keyRotation(Map<String, Object> body) {
        if (body.get("rotation") == null) return null;
        var rotation = Json.object(body.get("rotation"));
        var envelopes = new java.util.LinkedHashMap<Long, String>();
        Json.object(rotation.get("envelopes")).forEach((id, value) -> {
            if (!(value instanceof String wrapped) || envelopes.putIfAbsent(Long.parseLong(id), wrapped) != null)
                throw new IllegalArgumentException("Invalid group key envelope");
        });
        return new ChatRepository.KeyRotation(number(rotation, "expectedVersion"), Map.copyOf(envelopes));
    }

    private static long number(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (!(value instanceof Number number)) throw new IllegalArgumentException("Missing number: " + key);
        return number.longValue();
    }

    private static List<Long> messageIds(Map<String, Object> body) {
        return Json.array(body.get("messageIds")).stream().map(value -> {
            if (!(value instanceof Number number)) throw new IllegalArgumentException("Invalid message ID");
            return number.longValue();
        }).toList();
    }

    private static java.util.UUID optionalRequestId(Map<String, Object> body) {
        String value = optionalText(body, "clientRequestId");
        return value == null ? null : java.util.UUID.fromString(value);
    }

    private static Long optionalNumber(Map<String, Object> body, String key) {
        Object value = body.get(key);
        return value == null ? null : number(body, key);
    }

    private static java.time.Instant openedAt(Map<String, Object> body) {
        try {
            return java.time.Instant.parse(string(body, "openedAt"));
        } catch (java.time.format.DateTimeParseException error) {
            throw new IllegalArgumentException("Invalid application launch timestamp.");
        }
    }

    private static String optionalText(Map<String, Object> body, String key) {
        return body.get(key) == null ? null : string(body, key);
    }

    private static String string(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (!(value instanceof String text)) throw new IllegalArgumentException("Missing text: " + key);
        return text;
    }

    private static void respond(HttpServletResponse response, int status, Object body) throws IOException {
        byte[] bytes = Json.stringify(body).getBytes(StandardCharsets.UTF_8);
        response.setStatus(status);
        response.setContentType("application/json; charset=utf-8");
        response.setHeader("Cache-Control", "no-store");
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
    }
}
