# AegisJ

[![AegisJ CI](https://github.com/HAMED-PAYANDA/aegisj/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/HAMED-PAYANDA/aegisj/actions/workflows/ci.yml)
![Java 25](https://img.shields.io/badge/Java-25%20LTS-orange)
![Zero Runtime Dependencies](https://img.shields.io/badge/runtime%20dependencies-0-brightgreen)

**AegisJ** is a zero-dependency Layer-7 reverse proxy, lock-free rate limiter, and Web Application Firewall (WAF) engineered from scratch in pure Java 25 LTS.

## Architecture & Roadmap

- [x] **Milestone 1 — Core HTTP/1.1 Reverse Proxy:** Bounded byte-level HTTP/1.1 request parser, Virtual Thread connection handler (`Executors.newVirtualThreadPerTaskExecutor()`), header rewriting (`X-Forwarded-By`), strict socket timeouts, and JUnit 5 test suite.
- [x] **Milestone 2 — Traffic Control & Load Balancing:** Lock-free per-IP Token Bucket rate limiter (`ConcurrentHashMap` + `AtomicLong`) and SHA-256 Consistent Hashing multi-backend load balancer.
- [ ] **Milestone 3 — Security & Fault Tolerance:** TLS termination (`SSLServerSocket`), Layer-7 WAF inspection pipeline (SQLi, XSS, path traversal), active health checks, and a 3-state Circuit Breaker.
- [ ] **Milestone 4 — Observability & Demo:** Embedded pure-Java live telemetry dashboard (SSE), reproducible `wrk` benchmarks, and a one-command Docker Compose attack simulation.

## Requirements

- Eclipse Temurin JDK 25+
- Apache Maven 3.9+

## Quick Start

1. **Run the unit tests and compile:**
   ```bash
   mvn clean test
