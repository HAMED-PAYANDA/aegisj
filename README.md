# AegisJ

[![AegisJ CI](https://github.com/HAMED-PAYANDA/aegisj/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/HAMED-PAYANDA/aegisj/actions/workflows/ci.yml)
![Java 25](https://img.shields.io/badge/Java-25%20LTS-orange)
![Zero Runtime Dependencies](https://img.shields.io/badge/runtime%20dependencies-0-brightgreen)

**AegisJ** is a zero-dependency Layer-7 reverse proxy, lock-free rate limiter, Web Application Firewall (WAF), and live telemetry gateway engineered from scratch in pure Java 25 LTS.

## Interactive Architecture Explorer

[![AegisJ Interactive Request Pipeline](docs/assets/aegisj-pipeline.svg)](https://hamed-payanda.github.io/aegisj/)

*Click the animated diagram above to launch the interactive walkthrough (`Normal Request`, `429 Burst Flood`, `403 SQLi Attack`, and `503 Upstream Outage`).*

## Request Pipeline Architecture

```mermaid
flowchart LR
    C[Client / HTTPS or HTTP] --> TLS[TLS 1.3 Termination<br/>SSLServerSocket]
    TLS --> VT[Virtual Thread Per Connection]
    VT --> RL[Lock-Free GCRA Rate Limiter<br/>429 Too Many Requests]
    RL --> P[Bounded HTTP/1.1 Parser<br/>400 Bad Request]
    P --> WAF[Canonicalizing L7 WAF<br/>403 Forbidden]
    WAF --> LB[Consistent Hash / Round-Robin<br/>+ 3-State Circuit Breaker]
    LB -->|Healthy| UP[Upstream Pool]
    LB -->|All Open| CB[503 Service Unavailable]
    VT -.->|LongAdder + Ring Buffer| TEL[Embedded SSE Dashboard<br/>:9090]
