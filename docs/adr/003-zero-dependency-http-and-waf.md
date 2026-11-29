# ADR 003: Zero-Dependency Bounded HTTP/1.1 Parser and Canonicalizing WAF

- **Status:** Accepted
- **Date:** 2026-11-29

## Context
Relying on heavyweight web frameworks obscures protocol-level security mechanics such as header smuggling, unbounded payload memory exhaustion, and multi-encoding WAF bypasses.

## Decision
Implement a bounded byte-level HTTP/1.1 parser (`HttpRequestParser`) enforcing strict line/header/body caps, paired with a Layer-7 WAF (`WafEngine`) that performs multi-pass URL canonicalization (up to 3 passes plus backslash and null-byte normalization) before evaluating bounded regex signatures.

## Consequences
- **Positive:** Zero runtime dependencies (`0` third-party JARs in production), minimal container attack surface, and deterministic detection of double-encoded attacks such as `%252e%252e%252f`.
- **Positive:** Bounded regex quantifiers (`\\s{1,10}`) mitigate Regular Expression Denial of Service (ReDoS).
- **Trade-off:** Currently targets HTTP/1.1 with `Content-Length` bodies and `Connection: close`; chunked transfer encoding and HTTP/2 multiplexing remain future extensions.