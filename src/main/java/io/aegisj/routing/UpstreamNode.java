package io.aegisj.routing;

public record UpstreamNode(String host, int port) {
    public UpstreamNode {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Upstream host must not be blank");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Upstream port out of range: " + port);
        }
    }

    public String hostHeader() {
        return host + ":" + port;
    }

    public static UpstreamNode parse(String spec) {
        if (spec == null || spec.isBlank()) {
            throw new IllegalArgumentException("Upstream spec must not be blank");
        }
        int colon = spec.lastIndexOf(':');
        if (colon <= 0 || colon == spec.length() - 1) {
            throw new IllegalArgumentException("Invalid upstream spec (expected host:port): " + spec);
        }
        String host = spec.substring(0, colon).trim();
        int port = Integer.parseInt(spec.substring(colon + 1).trim());
        return new UpstreamNode(host, port);
    }
}