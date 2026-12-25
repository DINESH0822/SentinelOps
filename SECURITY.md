# SentinelOps Security Architecture & Controls

> **Status:** Security Baseline Policy (Phase 0 implements sanitized error responses, safe `X-Correlation-Id` log-injection protection, and `.gitignore`/`.env.example` secret hygiene; authentication/RBAC and ingestion protections are planned for Phases 1–6).

## 1. Defensive Mandate

SentinelOps is strictly a **defensive** security intelligence and incident response platform:
- All simulations and response actions target **only** designated local demo containers or simulated test entities.
- No real user credentials, external hosts, or arbitrary shell command execution are permitted.

## 2. Implemented Phase 0 Safeguards

- **Secret Hygiene:** `.gitignore` excludes `.env`, `.env.*` (except `.env.example`), `.pem`, `.key`, `.p12`, and `.jks` artifacts. `.env.example` contains placeholder values only.
- **Error Sanitization (`GlobalExceptionHandler` + `application.yml`):** Stack traces (`include-stacktrace: never`), raw exception classes, and internal database/infrastructure messages are suppressed in API responses.
- **Log & Header Injection Mitigation (`CorrelationIdFilter`):** Client `X-Correlation-Id` headers are validated against `^[A-Za-z0-9_-]{1,64}$`; invalid headers are discarded and replaced with server-generated UUIDs before writing to SLF4J MDC or response headers.

## 3. Planned Security Controls (Phases 1–6)

| Control | Design Specification | Planned Phase |
|---|---|---|
| Password Storage | BCrypt adaptive hashing; passwords never logged or persisted in audit logs | Phase 1 |
| Token Architecture | Short-lived HS256 JWT access tokens (`15m`) + opaque hashed refresh tokens with rotation, reuse detection, and server-side revocation | Phase 1 |
| RBAC Roles | `ADMIN`, `SECURITY_ANALYST`, `INCIDENT_RESPONDER`, `SRE_ENGINEER`, `VIEWER` enforced server-side via Spring Security `@PreAuthorize` | Phase 1 |
| Environment Isolation | Environment-level access checks binding users and producers to authorized environments | Phase 2 |
| Ingestion Protection | Producer API key / service token auth, payload size caps, strict DTO validation, Redis rate limiting, replay/dedup protection | Phase 2 |
| Response Guardrails | Strict allowlisted action types, target validation against local registered demo entities, timeout caps, mandatory human approval for sensitive actions, no silent retries of destructive actions | Phase 6 |
| Audit Redaction | Immutable audit log storing actor, action, target, correlation ID, and sanitized metadata — never tokens, passwords, or secrets | Phase 1+ |
