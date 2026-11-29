package io.aegisj.ratelimit;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

public final class TokenBucketRateLimiter {
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private final long emissionIntervalNanos;
    private final long burstWindowNanos;
    private final LongSupplier nanoClock;
    private final ConcurrentHashMap<String, AtomicLong> buckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiter(int capacity, int refillTokensPerSecond) {
        this(capacity, refillTokensPerSecond, System::nanoTime);
    }

    public TokenBucketRateLimiter(int capacity, int refillTokensPerSecond, LongSupplier nanoClock) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive: " + capacity);
        }
        if (refillTokensPerSecond <= 0 || refillTokensPerSecond > NANOS_PER_SECOND) {
            throw new IllegalArgumentException("refillTokensPerSecond out of range: " + refillTokensPerSecond);
        }
        this.emissionIntervalNanos = NANOS_PER_SECOND / refillTokensPerSecond;
        this.burstWindowNanos = Math.multiplyExact(capacity, emissionIntervalNanos);
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock must not be null");
    }

    public RateLimitDecision tryConsume(String clientKey) {
        if (clientKey == null || clientKey.isBlank()) {
            throw new IllegalArgumentException("clientKey must not be blank");
        }

        long now = nanoClock.getAsLong();
        AtomicLong tat = buckets.computeIfAbsent(clientKey, _ -> new AtomicLong(now));

        while (true) {
            long currentTat = tat.get();
            long base = (currentTat - now > 0) ? currentTat : now;
            long newTat = base + emissionIntervalNanos;
            long maxTat = now + burstWindowNanos;
            long excessNanos = newTat - maxTat;

            if (excessNanos > 0) {
                long retryAfterSeconds = (excessNanos + NANOS_PER_SECOND - 1) / NANOS_PER_SECOND;
                return RateLimitDecision.reject(retryAfterSeconds);
            }

            if (tat.compareAndSet(currentTat, newTat)) {
                long remaining = (maxTat - newTat) / emissionIntervalNanos;
                return RateLimitDecision.allow(remaining);
            }
        }
    }
}