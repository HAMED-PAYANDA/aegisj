package io.aegisj.resilience;

import java.util.Objects;
import java.util.function.LongSupplier;

public final class CircuitBreaker {
    private final int failureThreshold;
    private final long openDurationNanos;
    private final LongSupplier nanoClock;

    private CircuitState state = CircuitState.CLOSED;
    private int consecutiveFailures;
    private long openedAtNanos;
    private boolean halfOpenProbeInFlight;

    public CircuitBreaker(int failureThreshold, long openDurationNanos) {
        this(failureThreshold, openDurationNanos, System::nanoTime);
    }

    public CircuitBreaker(int failureThreshold, long openDurationNanos, LongSupplier nanoClock) {
        if (failureThreshold <= 0) {
            throw new IllegalArgumentException("failureThreshold must be positive: " + failureThreshold);
        }
        if (openDurationNanos <= 0) {
            throw new IllegalArgumentException("openDurationNanos must be positive: " + openDurationNanos);
        }
        this.failureThreshold = failureThreshold;
        this.openDurationNanos = openDurationNanos;
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock must not be null");
    }

    public synchronized boolean allowRequest() {
        if (state == CircuitState.CLOSED) {
            return true;
        }
        if (state == CircuitState.OPEN) {
            if (nanoClock.getAsLong() - openedAtNanos >= openDurationNanos) {
                state = CircuitState.HALF_OPEN;
                halfOpenProbeInFlight = true;
                return true;
            }
            return false;
        }
        if (!halfOpenProbeInFlight) {
            halfOpenProbeInFlight = true;
            return true;
        }
        return false;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
        halfOpenProbeInFlight = false;
        state = CircuitState.CLOSED;
    }

    public synchronized void recordFailure() {
        halfOpenProbeInFlight = false;
        if (state == CircuitState.HALF_OPEN) {
            tripOpen();
            return;
        }
        consecutiveFailures++;
        if (consecutiveFailures >= failureThreshold) {
            tripOpen();
        }
    }

    public synchronized CircuitState state() {
        return state;
    }

    private void tripOpen() {
        state = CircuitState.OPEN;
        openedAtNanos = nanoClock.getAsLong();
    }
}