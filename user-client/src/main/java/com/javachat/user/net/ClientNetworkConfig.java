package com.javachat.user.net;

import java.io.IOException;
import java.io.Reader;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Client-visible host and ports; never loads or exposes database credentials. */
public record ClientNetworkConfig(String host, int httpPort, int tcpPort) {
    public static ClientNetworkConfig load() throws IOException {
        Properties settings = new Properties();
        Path path = Path.of(System.getenv().getOrDefault("JAVA_CHAT_CONFIG", "config.properties"));
        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                settings.load(reader);
            }
        }
        String host = System.getenv().getOrDefault("JAVA_CHAT_SERVER_HOST",
                settings.getProperty("server.host", "127.0.0.1")).trim();
        int httpPort = port(System.getenv().getOrDefault("JAVA_CHAT_SERVER_PORT",
                settings.getProperty("server.port", "8080")));
        int tcpPort = port(System.getenv().getOrDefault("JAVA_CHAT_TCP_PORT",
                settings.getProperty("server.tcp.port", "9090")));
        if (!InetAddress.getByName(host).isLoopbackAddress())
            throw new IllegalArgumentException("Desktop server must use a loopback host");
        return new ClientNetworkConfig(host, httpPort, tcpPort);
    }

    public URI httpBase() {
        String address = host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
        return URI.create("http://" + address + ":" + httpPort);
    }

    private static int port(String value) {
        int port = Integer.parseInt(value.trim());
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid server port");
        return port;
    }
}
