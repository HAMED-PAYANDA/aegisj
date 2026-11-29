package io.aegisj.telemetry;

import java.time.Instant;

public record TelemetryEvent(
        String timestamp,
        int status,
        String action,
        String clientIp,
        String method,
        String target,
        String detail,
        double latencyMs
) {
    public static TelemetryEvent now(
            int status,
            String action,
            String clientIp,
            String method,
            String target,
            String detail,
            long latencyNanos
    ) {
        double ms = Math.round((latencyNanos / 1_000_000.0) * 100.0) / 100.0;
        return new TelemetryEvent(
                Instant.now().toString(),
                status,
                action,
                clientIp,
                method,
                target,
                detail,
                ms
        );
    }

    public String toJson() {
        return "{\"timestamp\":\"" + escapeJson(timestamp)
                + "\",\"status\":" + status
                + ",\"action\":\"" + escapeJson(action)
                + "\",\"clientIp\":\"" + escapeJson(clientIp)
                + "\",\"method\":\"" + escapeJson(method)
                + "\",\"target\":\"" + escapeJson(target)
                + "\",\"detail\":\"" + escapeJson(detail)
                + "\",\"latencyMs\":" + latencyMs
                + "}";
    }

    static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}