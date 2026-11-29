package io.aegisj.ratelimit;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class TokenBucketRateLimiterTest {
    private static final long ONE_SECOND_NANOS = 1_000_000_000L;

    @Test
    void allowsBurstUpToCapacityThenRejects() {
        AtomicLong clock = new AtomicLong(10 * ONE_SECOND_NANOS);
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(3, 1, clock::get);

        RateLimitDecision d1 = limiter.tryConsume("10.0.0.1");
        RateLimitDecision d2 = limiter.tryConsume("10.0.0.1");
        RateLimitDecision d3 = limiter.tryConsume("10.0.0.1");
        RateLimitDecision d4 = limiter.tryConsume("10.0.0.1");

        assertTrue(d1.allowed());
        assertEquals(2, d1.remainingTokens());
        assertTrue(d2.allowed());
        assertEquals(1, d2.remainingTokens());
        assertTrue(d3.allowed());
        assertEquals(0, d3.remainingTokens());
        assertFalse(d4.allowed());
        assertEquals(1, d4.retryAfterSeconds());
    }

    @Test
    void refillsTokensDeterministicallyOverTime() {
        AtomicLong clock = new AtomicLong(10 * ONE_SECOND_NANOS);
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(2, 1, clock::get);

        assertTrue(limiter.tryConsume("10.0.0.1").allowed());
        assertTrue(limiter.tryConsume("10.0.0.1").allowed());
        assertFalse(limiter.tryConsume("10.0.0.1").allowed());

        clock.addAndGet(2 * ONE_SECOND_NANOS);

        assertTrue(limiter.tryConsume("10.0.0.1").allowed());
        assertTrue(limiter.tryConsume("10.0.0.1").allowed());
        assertFalse(limiter.tryConsume("10.0.0.1").allowed());
    }

    @Test
    void isolatesBucketsPerClientIp() {
        AtomicLong clock = new AtomicLong(10 * ONE_SECOND_NANOS);
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(1, 1, clock::get);

        assertTrue(limiter.tryConsume("192.168.1.10").allowed());
        assertFalse(limiter.tryConsume("192.168.1.10").allowed());
        assertTrue(limiter.tryConsume("192.168.1.11").allowed());
    }

    @Test
    void enforcesExactCapacityUnderVirtualThreadContention() {
        int capacity = 25;
        int totalRequests = 100;
        AtomicLong frozenClock = new AtomicLong(100 * ONE_SECOND_NANOS);
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(capacity, 1, frozenClock::get);

        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger allowed = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < totalRequests; i++) {
                executor.submit(() -> {
                    try {
                        startGate.await();
                        if (limiter.tryConsume("203.0.113.5").allowed()) {
                            allowed.incrementAndGet();
                        } else {
                            rejected.incrementAndGet();
                        }
                    } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            startGate.countDown();
        }

        assertEquals(capacity, allowed.get());
        assertEquals(totalRequests - capacity, rejected.get());
    }
}