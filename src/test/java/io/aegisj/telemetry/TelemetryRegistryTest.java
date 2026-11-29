package io.aegisj.telemetry;

import io.aegisj.resilience.CircuitState;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.BlockingQueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelemetryRegistryTest {
    private static final String CLIENT_IP = "127.0.0.1";

    @Test
    void tracksCountersAndAverageLatency() {
        TelemetryRegistry registry = new TelemetryRegistry(
                () -> Map.of("127.0.0.1:9001", CircuitState.CLOSED));

        registry.recordForwarded(CLIENT_IP, "GET", "/api/items", "127.0.0.1:9001", 2_000_000L);
        registry.recordWafBlocked(CLIENT_IP, "GET", "/?q=1%20OR%201=1", "WAF-002", 1_000_000L);
        registry.recordRateLimited(CLIENT_IP, 1L, 1_000_000L);
        registry.recordCircuitOpen(CLIENT_IP, "GET", "/health", 4_000_000L);

        assertEquals(4, registry.totalRequests());
        assertEquals(1, registry.forwardedRequests());
        assertEquals(1, registry.wafBlockedRequests());
        assertEquals(1, registry.rateLimitedRequests());
        assertEquals(1, registry.circuitOpenRequests());
        assertEquals(2.0, registry.averageLatencyMs());

        String json = registry.snapshotJson();
        assertTrue(json.contains("\"totalRequests\":4"));
        assertTrue(json.contains("\"127.0.0.1:9001\":\"CLOSED\""));
    }

    @Test
    void capsRecentEventsAtMaximumCapacity() {
        TelemetryRegistry registry = new TelemetryRegistry();

        for (int i = 0; i < 75; i++) {
            registry.recordForwarded(CLIENT_IP, "GET", "/item/" + i, "127.0.0.1:9001", 500_000L);
        }

        assertEquals(75, registry.totalRequests());
        assertEquals(TelemetryRegistry.MAX_RECENT_EVENTS, registry.recentEvents().size());
        assertEquals("/item/74", registry.recentEvents().getFirst().target());
    }

    @Test
    void escapesSpecialCharactersInJsonSnapshot() {
        TelemetryRegistry registry = new TelemetryRegistry();
        registry.recordWafBlocked(CLIENT_IP, "POST", "/search?q=\"<script>\\n", "WAF-003", 500_000L);

        String json = registry.snapshotJson();
        assertTrue(json.contains("\\\"<script>\\\\n"));
    }

    @Test
    void notifiesSseSubscribersOnNewEvents() {
        TelemetryRegistry registry = new TelemetryRegistry();
        BlockingQueue<String> subscriber = registry.subscribe();

        registry.recordRateLimited(CLIENT_IP, 2L, 250_000L);

        assertNotNull(subscriber.poll());
        registry.unsubscribe(subscriber);
    }
}
