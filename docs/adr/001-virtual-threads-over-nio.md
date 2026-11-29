# ADR 001: Virtual Threads over Selector-Based NIO Event Loop

- **Status:** Accepted
- **Date:** 2026-11-29

## Context
A Layer-7 reverse proxy spends most of each request's lifetime blocked on network I/O (reading client sockets and streaming upstream responses). Historically, high-concurrency Java proxies required non-blocking `java.nio.channels.Selector` state machines or Netty.

## Decision
Use Java 25 Virtual Threads (`Executors.newVirtualThreadPerTaskExecutor()`) with blocking `Socket` and `SSLServerSocket` I/O.

## Consequences
- **Positive:** Linear, readable request pipeline (`RateLimit -> Parse -> WAF -> CircuitBreaker -> Forward`) with zero callback hell and zero external dependencies.
- **Positive:** Seamless TLS 1.3 support using `SSLServerSocket` without manually managing `SSLEngine` unwrap/wrap byte buffers.
- **Trade-off:** Requires avoiding synchronized blocks around network I/O to prevent carrier-thread pinning; all hot-path concurrency primitives use `AtomicLong`, `ConcurrentHashMap`, and `LongAdder`.