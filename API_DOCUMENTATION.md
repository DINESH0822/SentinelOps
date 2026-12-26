# SentinelOps API Documentation

> **Status:** Phase 1B Auth, User Governance, Audit Log & OpenAPI Endpoints Implemented. Subsequent `/api/v1` domain APIs remain planned for Phases 2–6.

## 1. Base Path & Conventions

- **Base URL:** `http://localhost:8083/api/v1`
- **Authentication:** `Authorization: Bearer <accessToken>` (HS256 JWT)
- **OpenAPI / Swagger UI (`dev` profile only):** `/swagger-ui.html`, `/v3/api-docs` (`springdoc-openapi-starter-webmvc-ui:2.5.0`; disabled by default in `application.yml`)
- **Correlation Header:** `X-Correlation-Id` (`^[A-Za-z0-9_-]{1,64}$`; safely regenerated if missing or malformed)
- **Timestamps:** ISO-8601 UTC strings

## 2. Standardized Response Envelope

Success response:

```json
{
  "success": true,
  "data": {},
  "error": null,
  "timestamp": "2026-12-26T14:00:00Z",
  "correlationId": "phase1b-probe"
}
```

Error response (sanitized — `400`, `401`, `403`, `404`, `409`, `500`):

```json
{
  "success": false,
  "data": null,
  "error": {
    "code": "ACCESS_DENIED",
    "message": "You do not have permission to perform this operation",
    "details": []
  },
  "timestamp": "2026-12-26T14:00:00Z",
  "correlationId": "6a2f8f82-2d13-48f0-9b34-7b8e5e6512d1"
}
```

## 3. Implemented Endpoints (Phases 0 – 1B)

| Method & Path | Access | Description |
|---|---|---|
| `GET /actuator/health` | Public | Health & liveness/readiness probes (Oracle DB check included) |
| `POST /api/v1/auth/register` | Public | Registers account (`VIEWER` role only, BCrypt hash, returns `201`) |
| `POST /api/v1/auth/login` | Public | Verifies credentials and issues JWT + opaque refresh token (`200`) |
| `POST /api/v1/auth/refresh` | Public | Atomically rotates refresh token; revokes entire token family on reuse (`200` / `401`) |
| `POST /api/v1/auth/logout` | Public / Bearer | Revokes refresh token family (`200` / `401` / `403` on owner mismatch) |
| `GET /api/v1/users/me` | Authenticated | Returns current `UserProfileResponse` (`401` if unauthenticated) |
| `PATCH /api/v1/users/{id}/roles` | `ADMIN` | Replaces assigned roles and audits `USER_ROLES_UPDATED` |
| `PATCH /api/v1/users/{id}/status` | `ADMIN` | Updates status (`ACTIVE`/`LOCKED`/`DISABLED`), revokes tokens if inactive |
| `GET /api/v1/audit-logs` | `ADMIN` | Paginated & filtered audit records (`action`, `outcome`, `actorUsername`, `correlationId`, `from`, `to`, `page`, `size`) |

## 4. Planned Endpoint Inventory (Phases 2–6)

| Domain | Endpoints | Target Phase |
|---|---|---|
| Environments | `GET/POST /environments`, `GET /environments/{id}`, `GET /environments/{id}/services` | Phase 2 |
| Telemetry Ingestion | `POST /events`, `POST /events/batch`, `GET /events`, `GET /events/{id}` | Phase 2 |
| Detection | `GET/POST /detection-rules`, `PATCH /detection-rules/{id}`, `GET /detections`, `GET /detections/{id}` | Phase 4 |
| Monitoring | `GET /services`, `GET /services/{id}/{health,metrics,dependencies}` | Phase 5 |
| Incidents | `GET/POST /incidents`, `GET /incidents/{id}`, `PATCH /incidents/{id}/status`, `POST /incidents/{id}/{assign,notes}`, `GET /incidents/{id}/timeline` | Phase 6 |
| Playbooks & Response | `GET/POST /playbooks`, `POST /incidents/{id}/response`, `GET /response-executions/{id}`, `POST /response-executions/{id}/approve` | Phase 6 |
| Notifications & Prometheus | `GET /notifications/stream` (SSE), `GET /actuator/prometheus` | Phase 5 / 6 |
