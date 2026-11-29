package io.aegisj.telemetry;

import io.aegisj.resilience.CircuitState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.LongAdder;

public final class TelemetryRegistry {
    static final int MAX_RECENT_EVENTS = 50;
    private static final int SUBSCRIBER_QUEUE_CAPACITY = 16;

    @FunctionalInterface
    public interface CircuitStateProvider {
        Map<String, CircuitState> snapshot();
    }

    private final LongAdder totalRequests = new LongAdder();
    private final LongAdder forwardedRequests = new LongAdder();
    private final LongAdder rateLimitedRequests = new LongAdder();
    private final LongAdder wafBlockedRequests = new LongAdder();
    private final LongAdder circuitOpenRequests = new LongAdder();
    private final LongAdder badGatewayRequests = new LongAdder();
    private final LongAdder badRequestCount = new LongAdder();
    private final LongAdder totalLatencyNanos = new LongAdder();

    private final ConcurrentLinkedDeque<TelemetryEvent> recentEvents = new ConcurrentLinkedDeque<>();
    private final CopyOnWriteArrayList<BlockingQueue<String>> subscribers = new CopyOnWriteArrayList<>();
    private final CircuitStateProvider circuitStateProvider;

    public TelemetryRegistry() {
        this(Map::of);
    }

    public TelemetryRegistry(CircuitStateProvider circuitStateProvider) {
        this.circuitStateProvider = Objects.requireNonNull(
                circuitStateProvider, "circuitStateProvider must not be null");
    }

    public void recordForwarded(String clientIp, String method, String target, String upstream, long latencyNanos) {
        forwardedRequests.increment();
        recordCommon(TelemetryEvent.now(200, "FORWARDED", clientIp, method, target, upstream, latencyNanos), latencyNanos);
    }

    public void recordRateLimited(String clientIp, long retryAfterSeconds, long latencyNanos) {
        rateLimitedRequests.increment();
        String detail = "retryAfter=" + retryAfterSeconds + "s";
        recordCommon(TelemetryEvent.now(429, "RATE_LIMITED", clientIp, "-", "-", detail, latencyNanos), latencyNanos);
    }

    public void recordWafBlocked(String clientIp, String method, String target, String ruleId, long latencyNanos) {
        wafBlockedRequests.increment();
        recordCommon(TelemetryEvent.now(403, "WAF_BLOCKED", clientIp, method, target, ruleId, latencyNanos), latencyNanos);
    }

    public void recordCircuitOpen(String clientIp, String method, String target, long latencyNanos) {
        circuitOpenRequests.increment();
        recordCommon(TelemetryEvent.now(503, "CIRCUIT_OPEN", clientIp, method, target, "all-circuits-open", latencyNanos), latencyNanos);
    }

    public void recordBadGateway(String clientIp, String method, String target, String detail, long latencyNanos) {
        badGatewayRequests.increment();
        recordCommon(TelemetryEvent.now(502, "BAD_GATEWAY", clientIp, method, target, detail, latencyNanos), latencyNanos);
    }

    public void recordBadRequest(String clientIp, long latencyNanos) {
        badRequestCount.increment();
        recordCommon(TelemetryEvent.now(400, "BAD_REQUEST", clientIp, "-", "-", "malformed-http", latencyNanos), latencyNanos);
    }

    public BlockingQueue<String> subscribe() {
        BlockingQueue<String> queue = new LinkedBlockingQueue<>(SUBSCRIBER_QUEUE_CAPACITY);
        subscribers.add(queue);
        return queue;
    }

    public void unsubscribe(BlockingQueue<String> queue) {
        subscribers.remove(queue);
    }

    public long totalRequests() {
        return totalRequests.sum();
    }

    public long forwardedRequests() {
        return forwardedRequests.sum();
    }

    public long rateLimitedRequests() {
        return rateLimitedRequests.sum();
    }

    public long wafBlockedRequests() {
        return wafBlockedRequests.sum();
    }

    public long circuitOpenRequests() {
        return circuitOpenRequests.sum();
    }

    public double averageLatencyMs() {
        long count = totalRequests.sum();
        if (count == 0) {
            return 0.0;
        }
        double avg = (totalLatencyNanos.sum() / (double) count) / 1_000_000.0;
        return Math.round(avg * 100.0) / 100.0;
    }

    public List<TelemetryEvent> recentEvents() {
        return new ArrayList<>(recentEvents);
    }

    public String snapshotJson() {
        StringBuilder sb = new StringBuilder(512);
        sb.append('{');
        sb.append("\"totalRequests\":").append(totalRequests.sum()).append(',');
        sb.append("\"forwarded\":").append(forwardedRequests.sum()).append(',');
        sb.append("\"rateLimited\":").append(rateLimitedRequests.sum()).append(',');
        sb.append("\"wafBlocked\":").append(wafBlockedRequests.sum()).append(',');
        sb.append("\"circuitOpen\":").append(circuitOpenRequests.sum()).append(',');
        sb.append("\"badGateway\":").append(badGatewayRequests.sum()).append(',');
        sb.append("\"badRequest\":").append(badRequestCount.sum()).append(',');
        sb.append("\"avgLatencyMs\":").append(averageLatencyMs()).append(',');

        sb.append("\"upstreams\":{");
        Map<String, CircuitState> states = circuitStateProvider.snapshot();
        boolean firstUpstream = true;
        for (Map.Entry<String, CircuitState> entry : states.entrySet()) {
            if (!firstUpstream) {
                sb.append(',');
            }
            firstUpstream = false;
            sb.append('"').append(TelemetryEvent.escapeJson(entry.getKey())).append("\":\"")
                    .append(entry.getValue().name()).append('"');
        }
        sb.append("},\"recentEvents\":[");

        boolean firstEvent = true;
        for (TelemetryEvent event : recentEvents) {
            if (!firstEvent) {
                sb.append(',');
            }
            firstEvent = false;
            sb.append(event.toJson());
        }
        sb.append("]}");
        return sb.toString();
    }

    private void recordCommon(TelemetryEvent event, long latencyNanos) {
        totalRequests.increment();
        totalLatencyNanos.add(Math.max(0L, latencyNanos));

        recentEvents.addFirst(event);
        while (recentEvents.size() > MAX_RECENT_EVENTS) {
            recentEvents.pollLast();
        }

        for (BlockingQueue<String> queue : subscribers) {
            queue.offer("update");
        }
    }
}
