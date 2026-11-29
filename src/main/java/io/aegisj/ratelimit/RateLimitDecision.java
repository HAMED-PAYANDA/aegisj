package io.aegisj.ratelimit;

public record RateLimitDecision(
        boolean allowed,
        long remainingTokens,
        long retryAfterSeconds
) {
    public static RateLimitDecision allow(long remainingTokens) {
        return new RateLimitDecision(true, remainingTokens, 0L);
    }

    public static RateLimitDecision reject(long retryAfterSeconds) {
        return new RateLimitDecision(false, 0L, Math.max(1L, retryAfterSeconds));
    }
}