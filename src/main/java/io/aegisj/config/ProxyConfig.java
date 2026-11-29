package io.aegisj.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public record ProxyConfig(
        int proxyPort,
        String upstreamHost,
        int upstreamPort,
        int socketTimeoutMs
) {
    public ProxyConfig {
        validatePort(proxyPort, "proxy.port");
        validatePort(upstreamPort, "upstream.port");
        if (upstreamHost == null || upstreamHost.isBlank()) {
            throw new IllegalArgumentException("upstream.host must not be blank");
        }
        if (socketTimeoutMs <= 0) {
            throw new IllegalArgumentException("socket.timeout.ms must be positive");
        }
    }

    public static ProxyConfig defaults() {
        return new ProxyConfig(8080, "127.0.0.1", 9000, 5000);
    }

    public static ProxyConfig load(Path configPath) throws IOException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(configPath)) {
            props.load(in);
        }
        int proxyPort = Integer.parseInt(props.getProperty("proxy.port", "8080").trim());
        String upstreamHost = props.getProperty("upstream.host", "127.0.0.1").trim();
        int upstreamPort = Integer.parseInt(props.getProperty("upstream.port", "9000").trim());
        int timeoutMs = Integer.parseInt(props.getProperty("socket.timeout.ms", "5000").trim());
        return new ProxyConfig(proxyPort, upstreamHost, upstreamPort, timeoutMs);
    }

    private static void validatePort(int port, String name) {
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException(name + " out of range: " + port);
        }
    }
}