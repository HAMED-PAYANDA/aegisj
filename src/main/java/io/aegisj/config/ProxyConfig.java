package io.aegisj.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Properties;

import io.aegisj.routing.LoadBalancingStrategy;
import io.aegisj.routing.UpstreamNode;

public record ProxyConfig(
        int proxyPort,
        List<UpstreamNode> upstreams,
        LoadBalancingStrategy loadBalancingStrategy,
        int socketTimeoutMs,
        int rateLimitCapacity,
        int rateLimitRefillPerSecond
) {
    private static final String DEFAULT_HOST = "127.0.0.1";

    public ProxyConfig {
        if (proxyPort < 1 || proxyPort > 65535) {
            throw new IllegalArgumentException("proxy.port out of range: " + proxyPort);
        }
        if (upstreams == null || upstreams.isEmpty()) {
            throw new IllegalArgumentException("At least one upstream node is required");
        }
        upstreams = List.copyOf(upstreams);
        Objects.requireNonNull(loadBalancingStrategy, "loadBalancingStrategy must not be null");
        if (socketTimeoutMs <= 0) {
            throw new IllegalArgumentException("socket.timeout.ms must be positive");
        }
        if (rateLimitCapacity <= 0) {
            throw new IllegalArgumentException("ratelimit.capacity must be positive");
        }
        if (rateLimitRefillPerSecond <= 0) {
            throw new IllegalArgumentException("ratelimit.refill.per.second must be positive");
        }
    }

    public static ProxyConfig defaults() {
        return new ProxyConfig(
                8080,
                List.of(new UpstreamNode(DEFAULT_HOST, 9001), new UpstreamNode(DEFAULT_HOST, 9002)),
                LoadBalancingStrategy.CONSISTENT_HASH,
                5000,
                10,
                2
        );
    }

    public static ProxyConfig load(Path configPath) throws IOException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(configPath)) {
            props.load(in);
        }

        int proxyPort = Integer.parseInt(props.getProperty("proxy.port", "8080").trim());
        List<UpstreamNode> upstreams = parseUpstreams(props);
        LoadBalancingStrategy strategy = LoadBalancingStrategy.fromProperty(
                props.getProperty("loadbalancer.strategy", "CONSISTENT_HASH"));
        int timeoutMs = Integer.parseInt(props.getProperty("socket.timeout.ms", "5000").trim());
        int capacity = Integer.parseInt(props.getProperty("ratelimit.capacity", "10").trim());
        int refill = Integer.parseInt(props.getProperty("ratelimit.refill.per.second", "2").trim());

        return new ProxyConfig(proxyPort, upstreams, strategy, timeoutMs, capacity, refill);
    }

    private static List<UpstreamNode> parseUpstreams(Properties props) {
        String rawNodes = props.getProperty("upstream.nodes");
        if (rawNodes != null && !rawNodes.isBlank()) {
            return Arrays.stream(rawNodes.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(UpstreamNode::parse)
                    .toList();
        }
        String host = props.getProperty("upstream.host", DEFAULT_HOST).trim();
        int port = Integer.parseInt(props.getProperty("upstream.port", "9000").trim());
        return List.of(new UpstreamNode(host, port));
    }
}