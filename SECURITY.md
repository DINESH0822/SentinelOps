# SentinelOps Security Architecture & Controls

> **Status:** Phase 1B Security Foundation Implemented & Verified (Stateless JWT, BCrypt, Refresh-Token Rotation & Reuse Revocation, 5-Role RBAC, Redacted Audit Logging).

## 1. Defensive Mandate

SentinelOps is strictly a **defensive** security intelligence and incident response platform:
- All simulations and response actions target **only** designated local demo containers or simulated test entities.
- No real user credentials, external hosts, or arbitrary shell command execution are permitted.

## 2. Implemented Safeguards (Phases 0 – 1B)

| Control | Implementation Details | Phase |
|---|---|---|
| **Secret Hygiene** | `.gitignore` excludes `.env`, `.env.*`, `.pem`, `.key`, `.p12`, `.jks`. All DB credentials and `JWT_SECRET` are supplied exclusively via environment variables; startup fails fast if `JWT_SECRET` is blank or `< 32` bytes. | Phase 0 / 1B |
| **Error Sanitization** | `GlobalExceptionHandler` (`include-stacktrace: never`) + JSON `RestAuthenticationEntryPoint` (`401`) & `RestAccessDeniedHandler` (`403`) never expose stack traces, SQL internals, or account enumeration hints. | Phase 0 / 1B |
| **Log & Header Injection Mitigation** | `CorrelationIdFilter` enforces `^[A-Za-z0-9_-]{1,64}$` on `X-Correlation-Id`, regenerating invalid values before MDC/response logging. | Phase 0 |
| **Password Hashing** | `BCryptPasswordEncoder` (`BCrypt`) hashes passwords on registration; plaintext passwords are never stored, returned in DTOs, or written to audit metadata. Timing-mitigated dummy hash check runs when accounts are not found. | Phase 1B |
| **Stateless JWT Access Tokens** | `JwtTokenService` (`jjwt 0.12.6`, HS256) issues short-lived (`15m` default) bearer tokens validated per request by `JwtAuthenticationFilter` (`SessionCreationPolicy.STATELESS`, CSRF disabled for bearer API, `UserDetailsServiceAutoConfiguration` excluded). | Phase 1B |
| **Refresh-Token Lifecycle** | `SecureRandom` `384-bit` opaque tokens; only `SHA-256` hex digests are persisted in `REFRESH_TOKENS` alongside `TOKEN_FAMILY_ID`, `EXPIRES_AT`, `REVOKED_AT`, and `REPLACED_BY_TOKEN_ID`. Concurrent rotation is serialized via Oracle `SELECT ... FOR UPDATE`. Reuse of any revoked token revokes its entire token family in an isolated `REQUIRES_NEW` transaction and logs `AUTH_TOKEN_REUSE_DETECTED`. | Phase 1B |
| **RBAC & Swagger Guard** | Server-side enforcement in `SecurityConfig` + `@EnableMethodSecurity` (`@PreAuthorize`) across `ADMIN`, `SECURITY_ANALYST`, `INCIDENT_RESPONDER`, `SRE_ENGINEER`, `VIEWER`. Public `/auth/register` always assigns `VIEWER`. Swagger UI / `/v3/api-docs` is disabled in base config and permitted only when `dev` profile enables `springdoc.swagger-ui.enabled=true`. | Phase 1B |
| **Redacted Immutable Audit Trail** | `AuditService` records auth/governance events in `REQUIRES_NEW` transactions (persisting even on failed auth/reuse exceptions) and runs `SensitiveDataRedactor` across metadata maps. | Phase 1B |

## 3. Phase 1B Role-Permission Matrix

| Endpoint / Capability | Unauth | VIEWER | SRE_ENGINEER | INCIDENT_RESPONDER | SECURITY_ANALYST | ADMIN |
|---|---|---|---|---|---|---|
| `POST /api/v1/auth/register` *(VIEWER only)* | Allow | Allow | Allow | Allow | Allow | Allow |
| `POST /api/v1/auth/{login,refresh,logout}` | Allow | Allow | Allow | Allow | Allow | Allow |
| `GET /actuator/health`, `/actuator/info` | Allow | Allow | Allow | Allow | Allow | Allow |
| `GET /api/v1/users/me` | `401` | `200` | `200` | `200` | `200` | `200` |
| `GET /api/v1/audit-logs` | `401` | `403` | `403` | `403` | `403` | `200` |
| `PATCH /api/v1/users/{id}/roles` | `401` | `403` | `403` | `403` | `403` | `200` |
| `PATCH /api/v1/users/{id}/status` | `401` | `403` | `403` | `403` | `403` | `200` |

## 4. Planned Security Controls (Phases 2–6)

- **Phase 2:** Environment-level isolation and authenticated/rate-limited producer telemetry ingestion (`Redis`).
- **Phase 6:** Allowlisted defensive playbook execution with target validation, timeouts, and human approval gates.
