# 🛡️ AegisJ: Zero-Dependency Layer-7 Reverse Proxy, WAF & Telemetry Gateway

[![AegisJ CI](https://github.com/HAMED-PAYANDA/aegisj/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/HAMED-PAYANDA/aegisj/actions/workflows/ci.yml)
![Java Version](https://img.shields.io/badge/Java-25%20LTS-orange?style=flat&logo=openjdk&logoColor=white)
![Zero Runtime Dependencies](https://img.shields.io/badge/Runtime%20Dependencies-0-brightgreen?style=flat)
![Concurrency](https://img.shields.io/badge/Concurrency-Virtual%20Threads-blue?style=flat)
![Security](https://img.shields.io/badge/Security-TLS%201.3%20%7C%20L7%20WAF-red?style=flat)
![Observability](https://img.shields.io/badge/Telemetry-Live%20SSE%20Dashboard-8A2BE2?style=flat)
![Docker](https://img.shields.io/badge/Docker-Compose%20Ready-2496ED?style=flat&logo=docker&logoColor=white)
![Tests](https://img.shields.io/badge/JUnit%205-23%20Passing-success?style=flat)
![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)
![Status](https://img.shields.io/badge/Status-v1.0.0%20Completed-success?style=flat)

## Overview

**AegisJ** is a production-grade, zero-dependency Layer-7 reverse proxy, lock-free rate limiter, Web Application Firewall (WAF), and live telemetry gateway engineered from scratch in pure **Java 25 LTS**. Built without frameworks or third-party runtime JARs, AegisJ combines Java Virtual Threads (`Executors.newVirtualThreadPerTaskExecutor()`), a lock-free GCRA Token Bucket rate limiter, SHA-256 Consistent Hashing load balancing, a 3-state Circuit Breaker with active TCP health probes, TLS 1.3 termination, and an embedded Server-Sent Events (SSE) observability dashboard.

---

## Interactive Architecture Explorer

[![AegisJ Interactive Request Pipeline](docs/assets/aegisj-pipeline.svg)](https://hamed-payanda.github.io/aegisj/)

*Click the animated diagram above to launch the interactive walkthrough (`Normal Request`, `429 Burst Flood`, `403 SQLi Attack`, and `503 Upstream Outage`).*

---

## 🏗️ Architecture Diagram

AegisJ processes every connection on an isolated Virtual Thread through a strict, fail-fast security and resilience pipeline while emitting lock-free metrics to the embedded telemetry server.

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
```

## 🏗️ Architecture Diagram

AegisJ processes every connection on an isolated Virtual Thread through a strict, fail-fast security and resilience pipeline while emitting lock-free metrics to the embedded telemetry server.

```mermaid
flowchart LR
    %% Styling and Theme configurations
    classDef client fill:#1D4ED8,stroke:#3B82F6,stroke-width:2px,color:#FFFFFF;
    classDef ingress fill:#5B21B6,stroke:#8B5CF6,stroke-width:2px,color:#FFFFFF;
    classDef vthread fill:#0891B2,stroke:#06B6D4,stroke-width:2px,color:#FFFFFF;
    classDef limiter fill:#D97706,stroke:#F59E0B,stroke-width:2px,color:#FFFFFF;
    classDef parser fill:#B45309,stroke:#D97706,stroke-width:2px,color:#FFFFFF;
    classDef waf fill:#DC2626,stroke:#EF4444,stroke-width:2px,color:#FFFFFF;
    classDef lb fill:#1E40AF,stroke:#3B82F6,stroke-width:2px,color:#FFFFFF;
    classDef upstream fill:#059669,stroke:#10B981,stroke-width:2px,color:#FFFFFF;
    classDef fail fill:#B91C1C,stroke:#EF4444,stroke-width:2px,color:#FFFFFF;
    classDef telemetry fill:#701A75,stroke:#D946EF,stroke-width:2px,color:#FFFFFF;

    C["💻 Client<br/><small>HTTPS or HTTP</small>"]:::client

    subgraph Ingress [" Ingress & Concurrency "]
        TLS["🔒 TLS 1.3 Termination<br/><small>SSLServerSocket</small>"]:::ingress
        VT["⚙️ Virtual Thread Per Connection<br/><small>Isolated Thread</small>"]:::vthread
    end

    subgraph Pipeline [" Security & Resilience Pipeline "]
        RL["⏱️ Lock-Free GCRA Rate Limiter<br/><b><font color='#FEE2E2'>429 Too Many Requests</font></b>"]:::limiter
        P["🔣 Bounded HTTP/1.1 Parser<br/><b><font color='#FEF3C7'>400 Bad Request</font></b>"]:::parser
        WAF["🛡️ Canonicalizing L7 WAF<br/><b><font color='#FEE2E2'>403 Forbidden</font></b>"]:::waf
    end

    subgraph Routing [" Routing & Fail-Fast Protection "]
        LB["🔀 Consistent Hash / Round-Robin<br/><small>+ 3-State Circuit Breaker</small>"]:::lb
        UP["🟢 Upstream Pool<br/><small>Backend Targets</small>"]:::upstream
        CB["🔴 503 Service Unavailable<br/><small>Fail-Fast Fallback</small>"]:::fail
    end

    subgraph Telemetry [" Telemetry & Metrics "]
        TEL["📊 Embedded SSE Dashboard<br/><b><code>:9090</code></b><br/><small>Lock-Free Telemetry Server</small>"]:::telemetry
    end

    %% Connections
    C -->|Requests| TLS
    TLS -->|Terminated Stream| VT
    VT -->|Pipeline Entry| RL
    RL --> P
    P --> WAF
    WAF -->|Clean Traffic| LB
    
    LB -->|Healthy| UP
    LB -->|All Open| CB
    
    VT -.->|LongAdder + Ring Buffer| TEL

    %% Subgraph Styling
    style Ingress fill:#0F172A,stroke:#38BDF8,stroke-width:1px,stroke-dasharray: 5 5,color:#38BDF8;
    style Pipeline fill:#0F172A,stroke:#F59E0B,stroke-width:1px,stroke-dasharray: 5 5,color:#F59E0B;
    style Routing fill:#0F172A,stroke:#10B981,stroke-width:1px,stroke-dasharray: 5 5,color:#10B981;
    style Telemetry fill:#0F172A,stroke:#D946EF,stroke-width:1px,stroke-dasharray: 5 5,color:#D946EF;
```

---

## 📸 Visual Proof & Demos

Here is a look at every AegisJ defense and observability layer verified end-to-end:

### 1. Live SSE Telemetry Dashboard (`:9090`)
*Real-time dark-mode observability UI streaming `200`, `403`, `429`, and `503` events, upstream circuit states, and average latency (`5.79 ms`) over Server-Sent Events.*
![AegisJ Live Telemetry Dashboard](Demo%205.png)

### 2. Full Attack & Traffic Simulation (`./scripts/demo-attack.sh`)
*Automated end-to-end verification executing legitimate consistent-hashed traffic, SQLi/LFI/XSS WAF blocks (`403`), and burst flood rate limiting (`429`) across two live upstreams.*
![Full Attack Simulation](Demo%204.png)

### 3. Layer-7 WAF Blocking (`403`) & Circuit Breaker Fail-Fast (`503`)
*Intercepts SQL injection (`WAF-002`) and double-encoded path traversal (`WAF-001`) before reaching backends, then trips circuits `OPEN` to fail fast with `503 Service Unavailable` during upstream outages.*
![WAF and Circuit Breaker](Demo%203.png)

### 4. Lock-Free Rate Limiting (`429`) & Consistent Hashing Load Balancing
*Splits legitimate traffic deterministically across ports `9001` and `9002` via a SHA-256 hash ring, then rejects burst requests 11–15 with `429 Too Many Requests` (`Retry-After: 1s`).*
![Rate Limiting and Load Balancing](Demo%202.png)

### 5. Core HTTP/1.1 Reverse Proxy & Graceful Gateway Errors (`200` / `502`)
*Bounded byte-level HTTP/1.1 request forwarding over Virtual Threads with `200 OK` streaming and clean `502 Bad Gateway` handling when an upstream drops.*
![Core Reverse Proxy](Demo%201.png)

---

## ✨ Key Features

1. **Zero Runtime Dependencies:** Built 100% on the Java 25 Standard Library (`java.net`, `javax.net.ssl`, `jdk.httpserver`, `java.util.concurrent`) for a minimal attack surface and fast container startup.
2. **Virtual-Thread Concurrency:** Spawns a lightweight Virtual Thread per accepted socket with strict timeouts (`5000 ms`) to prevent Slowloris and thread-pool exhaustion.
3. **Lock-Free GCRA Rate Limiter:** Enforces per-IP burst and refill limits using `ConcurrentHashMap` + `AtomicLong` CAS loops before HTTP parsing—dropping floods in sub-millisecond latency with `429` and `Retry-After`.
4. **Canonicalizing Layer-7 WAF:** Performs up to 3-pass URL decoding, backslash/null-byte normalization, and ReDoS-safe regex inspection to block path traversal (`WAF-001`), SQL injection (`WAF-002`), and XSS (`WAF-003`) with `403 Forbidden`.
5. **Consistent Hashing & Circuit Breakers:** Routes traffic across multiple backends using a SHA-256 `TreeMap` ring (150 virtual nodes/backend) or Round-Robin, backed by per-node `CLOSED`/`OPEN`/`HALF_OPEN` circuit breakers and background TCP health probes.
6. **TLS 1.3 Termination:** Supports HTTPS via `SSLServerSocket` (`TLSv1.3`/`TLSv1.2`) and PKCS12 keystores with environment-variable password injection (`AEGIS_TLS_PASSWORD`).
7. **Live SSE Telemetry Dashboard:** Streams `LongAdder` counters, circuit states, and a 50-event ring buffer to a built-in dark-mode UI (`:9090/`) via `/events` (SSE) and `/metrics` (JSON).
8. **Automated CI/CD & Containerization:** Includes GitHub Actions (`ci.yml`) running all 23 JUnit 5 tests on Java 25, plus a multi-stage non-root `Dockerfile` and `docker-compose.yml` demo stack.

---

## 🧰 Core Tech Stack

| Category | Technology / Tool | Details |
| :--- | :--- | :--- |
| **Language & Runtime** | Java 25 LTS (Eclipse Temurin) | Virtual Threads, Records, Pattern Matching |
| **Networking & TLS** | `java.net.Socket`, `SSLServerSocket` | Raw HTTP/1.1 streaming, TLSv1.3 / TLSv1.2 |
| **Concurrency** | `AtomicLong`, `LongAdder`, `ConcurrentHashMap` | Lock-free GCRA rate limiting & telemetry |
| **Observability** | `jdk.httpserver.HttpServer` | Embedded SSE (`/events`) & JSON (`/metrics`) |
| **Testing** | JUnit 5 (Jupiter) | 23 unit & 100-Virtual-Thread contention tests |
| **Build & CI/CD** | Apache Maven, GitHub Actions | Automated build & test pipeline (`ci.yml`) |
| **Containerization** | Docker & Docker Compose | Multi-stage Alpine JRE 25 non-root image |

---

## 📐 Architecture Decision Records (ADRs)
ADR 001: Virtual Threads over Selector-Based NIO Event Loop
ADR 002: Lock-Free GCRA Token Bucket Rate Limiter
ADR 003: Zero-Dependency Bounded HTTP/1.1 Parser and Canonicalizing WAF

---

## 📂 Repository Structure
``` Plaintext 
.
├── .github/
│   └── workflows/
│       └── ci.yml                       # GitHub Actions CI/CD (JDK 25 + Maven)
├── config/
│   ├── aegis.properties                 # Local proxy, WAF, circuit breaker & telemetry config
│   └── aegis.docker.properties          # Docker Compose networking config
├── docs/
│   ├── adr/                             # Architecture Decision Records (001–003)
│   ├── assets/
│   │   └── aegisj-pipeline.svg          # Pure CSS-animated README architecture preview
│   └── index.html                       # Interactive GitHub Pages pipeline explorer
├── scripts/
│   └── demo-attack.sh                   # Automated 200 / 403 / 429 live demo script
├── src/
│   ├── main/java/io/aegisj/
│   │   ├── config/                      # ProxyConfig record & property loader
│   │   ├── core/                        # ReverseProxyServer (Virtual Thread pipeline)
│   │   ├── http/                        # Bounded HTTP/1.1 parser & request model
│   │   ├── ratelimit/                   # Lock-free GCRA TokenBucketRateLimiter
│   │   ├── resilience/                  # 3-state CircuitBreaker & UpstreamHealthMonitor
│   │   ├── routing/                     # ConsistentHashLoadBalancer & RoundRobinLoadBalancer
│   │   ├── telemetry/                   # TelemetryRegistry & SSE TelemetryDashboardServer
│   │   ├── tls/                         # TlsContextFactory (TLSv1.3 PKCS12)
│   │   ├── waf/                         # Canonicalizing Layer-7 WafEngine
│   │   └── AegisMain.java               # Application entry point
│   └── test/java/io/aegisj/             # 23 JUnit 5 unit & concurrency tests
├── .gitattributes                       # Keeps docs/ excluded from Java 100% language stats
├── .gitignore                           # Excludes build artifacts & local .p12 keystores
├── Dockerfile                           # Multi-stage Temurin 25 non-root container build
├── docker-compose.yml                   # 3-container stack (AegisJ + 2 pure-Java upstreams)
├── pom.xml                              # Maven configuration (0 runtime dependencies)
├── Demo 1.png ... Demo 5.png            # Visual verification proofs
├── LICENSE                              # MIT License
└── README.md                            # Project Documentation
```

---

## 💻 Local Setup & Execution

Option 1: One-Command Docker Compose Demo

1. Clone and launch the 3-container stack:
``` Bash
git clone [https://github.com/HAMED-PAYANDA/aegisj.git](https://github.com/HAMED-PAYANDA/aegisj.git)
cd aegisj
docker compose up --build
```
2. Open the live telemetry dashboard:
Navigate to http://localhost:9090/ in your browser.

3. Run the automated attack & traffic simulation:
``` Bash
./scripts/demo-attack.sh
```

Option 2: Run Locally with JDK 25 & Maven

1. Clone and run all 23 unit tests:
``` Bash
git clone [https://github.com/HAMED-PAYANDA/aegisj.git](https://github.com/HAMED-PAYANDA/aegisj.git)
cd aegisj
mvn clean test
```
2. Start two local upstream backends (in separate terminals):
``` Bash
jwebserver -p 9001
jwebserver -p 9002
```
3. Launch AegisJ:
``` Bash
java -cp target/classes io.aegisj.AegisMain
```
4. Inspect telemetry and run the demo script:
Open http://localhost:9090/ and run ./scripts/demo-attack.sh.
(To enable TLS 1.3 locally, generate a PKCS12 keystore with keytool, set tls.enabled=true in config/aegis.properties, and pass the password via AEGIS_TLS_PASSWORD.)

---


## 📄 License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

---

## 👤 Author

**Hamed Payanda**
* **GitHub:** [@HAMED-PAYANDA](https://github.com/HAMED-PAYANDA)
* - **Live Architecture Explorer:** [hamed-payanda.github.io/aegisj](https://hamed-payanda.github.io/aegisj/)


