# SentinelOps

**Real-Time Security Intelligence & Production Incident Response Platform**

> [!NOTE]
> **Current Stage:** **Phase 0 Verified (Stopped at Phase 0 Gate — Awaiting Approval for Phase 1)**.
> The isolated Git repository, project skeleton, Maven Wrapper + Spring Boot `3.3.4` backend foundation, automated Phase 0 test suite (`8/8` passing), live port `8083` `/actuator/health` startup check, and architecture docs are complete.
> Oracle XE 21c (`XEPDB1`) and Docker Desktop (for Redis, RabbitMQ, observability, and containers) are **not yet installed on this host** and are required before Phase 1 database and Phase 3+ infrastructure work can execute locally.

---

## Overview

SentinelOps is an enterprise-style **defensive** security monitoring and production incident response platform built to monitor isolated local simulated applications and containerized services. It is designed to ingest structured security and operational telemetry, normalize events, evaluate explainable detection rules, correlate cross-service evidence, manage full incident lifecycles, and execute target-validated, approval-gated response playbooks.

**Defensive Boundary:** SentinelOps never performs unauthorized penetration testing, attacks external targets, harvests real credentials, or executes arbitrary shell commands.

## Verified vs. Planned Technology Stack

| Layer | Status | Stack |
|---|---|---|
| Backend Core | **Implemented (Phase 0)** | Java `21.0.12.1` (Temurin), Spring Boot `3.3.4`, Spring Web, Actuator, Validation, Maven Wrapper `3.9.12` |
| Backend Modules & Security | **Planned (Phases 1–6)** | Spring Security, JWT (`jjwt 0.12.6`), Spring Data JPA, Hibernate `6.5.3.Final`, Springdoc OpenAPI `2.5.0` |
| Database | **Blocked (Host has 10g XE, needs 21c XE)** | Oracle Database XE 21c (`jdbc:oracle:thin:@localhost:1521/XEPDB1`), schema `SENTINELOPS_APP`, `ojdbc11` (`21.9.0.0`), Flyway `10.10.0` (`flyway-database-oracle`), `ddl-auto=validate` |
| Messaging & Cache | **Blocked (No Docker/services installed)** | RabbitMQ (`spring-amqp 3.1.7`), Redis (`lettuce 6.3.2`) |
| Observability | **Not Started (Phase 5/7)** | OpenTelemetry (`1.37.0`), Micrometer (`1.13.4`), Prometheus, Grafana, Grafana Loki, OTel Collector |
| Frontend | **Not Started (Phase 8)** | React, TypeScript, Vite, Tailwind CSS, Recharts, Server-Sent Events (SSE) |
| Simulators | **Not Started (Phase 7)** | Isolated local `auth-service`, `payment-service`, `order-service`, `attack-simulator`, `failure-simulator` |

## Repository Structure

```text
SentinelOps/
├── backend/          Spring Boot 3.3.4 modular monolith + Maven Wrapper (Phase 0 verified)
├── frontend/         React + TypeScript + Vite UI (Skeleton only — Planned Phase 8)
├── simulator/        Isolated demo microservices & generators (Skeleton only — Planned Phase 7)
├── infrastructure/   Docker, Prometheus, Grafana, Loki, OTel, RabbitMQ (Skeleton only — Planned Phases 1, 7)
├── docs/             ADRs and subsystem docs (`ADR-0001` complete)
├── .github/workflows/ CI pipelines (Skeleton only — Planned Phase 8)
├── .env.example      Template environment variables (zero real secrets)
├── ARCHITECTURE.md
├── DATABASE_DESIGN.md
├── API_DOCUMENTATION.md
├── SECURITY.md
├── TESTING.md
└── IMPLEMENTATION_STATUS.md
```

## Isolation Guarantees

- **Filesystem & Git:** Initialized as an independent Git repository (`main`) inside `SentinelOps/` with zero modifications to sibling projects.
- **Ports:** Backend defaults to `8083` (`SERVER_PORT`, verified free on host); Frontend targets `5173`. (Note: unrelated Desktop project `springbootweb1` also configures `8083` in its properties and must not run simultaneously.)
- **Database Schema:** Dedicated Oracle XE 21c pluggable database `XEPDB1` and dedicated schema `SENTINELOPS_APP` planned for Phase 1. Existing host Oracle 10g XE (`10.2.0.1.0`, SID `XE`) schemas remain untouched.

## Phase 0 Verification Commands

```powershell
cd backend
.\mvnw.cmd clean test -o
.\mvnw.cmd package -o
java -jar target\sentinelops-backend-0.1.0-SNAPSHOT.jar
# Probe in a separate shell: http://localhost:8083/actuator/health
```

Verified results (`2026-12-25`):
- `.\mvnw.cmd clean test -o`: `8/8` tests passing (`0` failures, `0` errors, `0` skipped)
- `.\mvnw.cmd package -o`: `BUILD SUCCESS` (`sentinelops-backend-0.1.0-SNAPSHOT.jar`)
- Runtime startup on port `8083`: `/actuator/health` returned `HTTP 200` (`{"status":"UP","groups":["liveness","readiness"]}`)

See [IMPLEMENTATION_STATUS.md](./IMPLEMENTATION_STATUS.md) for the complete breakdown of Completed, Partially Completed, Blocked, and Not Started items.
