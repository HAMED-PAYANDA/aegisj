# ADR 002: Lock-Free GCRA Token Bucket Rate Limiter

- **Status:** Accepted
- **Date:** 2026-11-29

## Context
Per-IP rate limiting runs on every accepted connection before HTTP parsing. Using `synchronized` per-bucket locks or background refill threads creates contention and scheduler overhead under burst floods.

## Decision
Implement the Generic Cell Rate Algorithm (GCRA) equivalent of a Token Bucket storing a single Theoretical Arrival Time (`AtomicLong`) per client IP in a `ConcurrentHashMap`, updated via lock-free `compareAndSet` loops against `System.nanoTime()`.

## Consequences
- **Positive:** Constant $O(1)$ memory per active IP (one `AtomicLong`), zero background refill threads, and exact burst enforcement verified under 100-Virtual-Thread contention tests.
- **Positive:** Monotonic `System.nanoTime()` clock prevents NTP wall-clock jumps from breaking token accounting.
- **Trade-off:** Long-running production deployments should periodically evict idle IP entries from the `ConcurrentHashMap` to bound memory under distributed botnets.