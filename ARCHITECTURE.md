# SentinelOps Architecture

> **Status:** Baseline Architectural Blueprint (Phase 0 Implemented: `shared` foundation + package boundaries; Phases 1–8 Planned).

## 1. Architectural Style

SentinelOps uses a **Modular Monolith** backend (`com.sentinelops`) paired with an asynchronous **RabbitMQ** event backbone, **Redis** cache/rate-limit store, **Oracle XE 21c (`XEPDB1`)** relational store, dedicated **observability stack** (Prometheus, Grafana, Loki, OpenTelemetry Collector), **isolated simulator containers**, and a **React/TypeScript** operations console.

A modular monolith keeps transactional state transitions (e.g., incident creation + audit trail + transactional outbox insert) strictly ACID inside Oracle without distributed two-phase commits, while preserving clean package boundaries so ingestion, detection, correlation, and response scale asynchronously via RabbitMQ.

## 2. Package Layout & Dependency Rules

```text
com.sentinelops
├── shared/                  Cross-cutting config, error envelope, correlation MDC, validation, security helpers
│   ├── config/
│   ├── exception/
│   ├── observability/
│   ├── response/
│   ├── security/
│   └── validation/
├── identity/                Module A: Users, roles, JWT access & refresh token rotation
├── environment/             Module B: Environments, service registry, environment isolation
├── telemetry/               Canonical event envelopes & retention metadata
├── ingestion/               Module C: Authenticated single/batch intake, schema validation, rate limits, dedup
├── normalization/           Raw payload -> canonical security/system event transformation
├── detection/               Module D: Configurable rules, thresholds, sliding windows, risk scoring
├── threatintelligence/      Test IP watchlists/blocklists for enrichment
├── correlation/             Module F: Evidence-based correlation groups (time, service, correlationId, deps)
├── incidents/               Module G: Incident lifecycle state machine & immutable history
├── monitoring/              Module E: Health rules, SLO calculations, Prometheus queries, service dependencies
├── tracing/                 OpenTelemetry trace reference views
├── playbooks/               Module H: Allowlisted defensive playbook definitions
├── response/                Module H: Approval-gated execution, timeouts, recovery verification
├── notifications/           Module I: Alert rules, in-app notifications, SSE live stream
├── audit/                   Module J: Immutable redacted audit trail
└── reporting/               Module J: Authorized paginated exports
```

### Enforced Boundary Rules (Verified by `ModuleBoundaryTest`)

1. **`shared/*` must never depend on any domain module.**
2. **Controllers remain thin:** request validation, authorization annotations, and DTO mapping only; business rules live in module services.
3. **No circular dependencies across modules:** domain flows follow a clear DAG (`ingestion -> normalization -> detection/monitoring -> correlation -> incidents -> playbooks/response -> notifications/audit`).
4. **No entity exposure in REST APIs:** controllers strictly accept and return explicit DTOs / `ApiResponse<T>`.

## 3. Target Event-Driven Pipeline (Planned: Phases 2–3)

```text
Producers / Simulators
   │  HTTPS + Producer API Key / JWT + X-Correlation-Id
   ▼
[Ingestion REST API] ──(Rate Limit: Redis)──▶ [Schema & Size Validation]
   │
   ├─(Idempotency Key check)──▶ [Oracle: PROCESSED_EVENTS / OUTBOX_EVENTS]
   │
   ▼  (Transactional Outbox Relay + Publisher Confirms)
[RabbitMQ Durable Topic/Direct Exchanges]
   ├──▶ Normalization & Detection Consumers (Ack / Bounded Retry / DLQ)
   ├──▶ Production Monitoring & Health Consumers
   └──▶ Correlation & Incident Engine ──▶ SSE Live Stream (Notifications)
```

## 4. Reliability & Consistency Principles

- **At-Least-Once Delivery:** RabbitMQ consumers assume at-least-once delivery and enforce idempotency using a durable `PROCESSED_EVENTS` table keyed by `(consumer_group, event_id)`.
- **Transactional Outbox:** State changes that publish downstream domain events write to `OUTBOX_EVENTS` in the same Oracle transaction before relay to RabbitMQ with publisher confirms.
- **No Blocking DB Locks on External Calls:** Health checks, Prometheus/Loki queries, and response actions execute outside open database transactions.
- **Graceful Shutdown:** Enabled (`server.shutdown: graceful`, 20s timeout) to drain in-flight HTTP requests and RabbitMQ acknowledgements safely.

## 5. Architecture Decision Records

- [ADR-0001: Platform Stack, Compatibility Baseline, and Project Isolation](./docs/decisions/ADR-0001-platform-stack-and-isolation.md)
