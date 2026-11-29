package io.aegisj.resilience;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import io.aegisj.routing.LoadBalancer;
import io.aegisj.routing.UpstreamNode;

public final class UpstreamHealthMonitor implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(UpstreamHealthMonitor.class.getName());
    private static final int PROBE_TIMEOUT_MS = 1_500;

    private final List<UpstreamNode> nodes;
    private final Map<UpstreamNode, CircuitBreaker> breakers = new ConcurrentHashMap<>();
    private final long healthCheckIntervalMs;
    private final ScheduledExecutorService scheduler;

    public UpstreamHealthMonitor(
            List<UpstreamNode> nodes,
            int failureThreshold,
            long openDurationMs,
            long healthCheckIntervalMs
    ) {
        if (nodes == null || nodes.isEmpty()) {
            throw new IllegalArgumentException("At least one upstream node is required");
        }
        this.nodes = List.copyOf(nodes);
        this.healthCheckIntervalMs = healthCheckIntervalMs;
        long openDurationNanos = TimeUnit.MILLISECONDS.toNanos(openDurationMs);
        for (UpstreamNode node : this.nodes) {
            breakers.put(node, new CircuitBreaker(failureThreshold, openDurationNanos));
        }
        this.scheduler = Executors.newSingleThreadScheduledExecutor(
                Thread.ofVirtual().name("aegis-health-", 0).factory());
    }

    public void startActiveChecks() {
        if (healthCheckIntervalMs <= 0) {
            return;
        }
        scheduler.scheduleAtFixedRate(
                this::probeAllNodes,
                healthCheckIntervalMs,
                healthCheckIntervalMs,
                TimeUnit.MILLISECONDS
        );
    }

    public Optional<UpstreamNode> selectHealthyNode(LoadBalancer loadBalancer, String routingKey) {
        UpstreamNode primary = loadBalancer.select(routingKey);
        if (allowNode(primary)) {
            return Optional.of(primary);
        }
        for (UpstreamNode candidate : loadBalancer.nodes()) {
            if (!candidate.equals(primary) && allowNode(candidate)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    public void recordSuccess(UpstreamNode node) {
        CircuitBreaker breaker = breakers.get(node);
        if (breaker != null) {
            breaker.recordSuccess();
        }
    }

    public void recordFailure(UpstreamNode node) {
        CircuitBreaker breaker = breakers.get(node);
        if (breaker != null) {
            CircuitState before = breaker.state();
            breaker.recordFailure();
            if (before != CircuitState.OPEN && breaker.state() == CircuitState.OPEN) {
                LOGGER.warning(() -> "[AegisJ] Circuit OPEN for upstream %s".formatted(node.hostHeader()));
            }
        }
    }

    public Map<String, CircuitState> snapshotStates() {
        Map<String, CircuitState> snapshot = new LinkedHashMap<>();
        for (UpstreamNode node : nodes) {
            CircuitBreaker breaker = breakers.get(node);
            snapshot.put(node.hostHeader(), (breaker != null) ? breaker.state() : CircuitState.CLOSED);
        }
        return Collections.unmodifiableMap(snapshot);
    }

    private boolean allowNode(UpstreamNode node) {
        CircuitBreaker breaker = breakers.get(node);
        return breaker == null || breaker.allowRequest();
    }

    private void probeAllNodes() {
        for (UpstreamNode node : nodes) {
            try (Socket probe = new Socket()) {
                probe.connect(new InetSocketAddress(node.host(), node.port()), PROBE_TIMEOUT_MS);
                CircuitBreaker breaker = breakers.get(node);
                if (breaker != null && breaker.state() != CircuitState.CLOSED) {
                    breaker.recordSuccess();
                    LOGGER.info(() -> "[AegisJ] Health check recovered upstream %s".formatted(node.hostHeader()));
                }
            } catch (IOException _) {
                recordFailure(node);
            }
        }
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }
}