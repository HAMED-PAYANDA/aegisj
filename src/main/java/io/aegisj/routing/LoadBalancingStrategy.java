package io.aegisj.routing;

import java.util.Locale;

public enum LoadBalancingStrategy {
    ROUND_ROBIN,
    CONSISTENT_HASH;

    public static LoadBalancingStrategy fromProperty(String raw) {
        if (raw == null || raw.isBlank()) {
            return CONSISTENT_HASH;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "ROUND_ROBIN" -> ROUND_ROBIN;
            case "CONSISTENT_HASH" -> CONSISTENT_HASH;
            default -> throw new IllegalArgumentException("Unknown load balancing strategy: " + raw);
        };
    }
}