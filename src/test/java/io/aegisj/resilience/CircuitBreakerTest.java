package io.aegisj.resilience;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class CircuitBreakerTest {
    private static final long ONE_SECOND_NANOS = 1_000_000_000L;

    @Test
    void tripsOpenAfterConsecutiveFailures() {
        AtomicLong clock = new AtomicLong(10 * ONE_SECOND_NANOS);
        CircuitBreaker breaker = new CircuitBreaker(3, 5 * ONE_SECOND_NANOS, clock::get);

        assertEquals(CircuitState.CLOSED, breaker.state());
        breaker.recordFailure();
        breaker.recordFailure();
        assertTrue(breaker.allowRequest());

        breaker.recordFailure();
        assertEquals(CircuitState.OPEN, breaker.state());
        assertFalse(breaker.allowRequest());
    }

    @Test
    void transitionsToHalfOpenAfterCooldownAndRecoversOnSuccess() {
        AtomicLong clock = new AtomicLong(10 * ONE_SECOND_NANOS);
        CircuitBreaker breaker = new CircuitBreaker(2, 5 * ONE_SECOND_NANOS, clock::get);

        breaker.recordFailure();
        breaker.recordFailure();
        assertEquals(CircuitState.OPEN, breaker.state());
        assertFalse(breaker.allowRequest());

        clock.addAndGet(5 * ONE_SECOND_NANOS);
        assertTrue(breaker.allowRequest());
        assertEquals(CircuitState.HALF_OPEN, breaker.state());
        assertFalse(breaker.allowRequest());

        breaker.recordSuccess();
        assertEquals(CircuitState.CLOSED, breaker.state());
        assertTrue(breaker.allowRequest());
    }

    @Test
    void reopensImmediatelyWhenHalfOpenProbeFails() {
        AtomicLong clock = new AtomicLong(10 * ONE_SECOND_NANOS);
        CircuitBreaker breaker = new CircuitBreaker(1, 5 * ONE_SECOND_NANOS, clock::get);

        breaker.recordFailure();
        assertEquals(CircuitState.OPEN, breaker.state());

        clock.addAndGet(5 * ONE_SECOND_NANOS);
        assertTrue(breaker.allowRequest());
        assertEquals(CircuitState.HALF_OPEN, breaker.state());

        breaker.recordFailure();
        assertEquals(CircuitState.OPEN, breaker.state());
        assertFalse(breaker.allowRequest());
    }
}