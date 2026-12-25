# SentinelOps API Documentation

> **Status:** Contract Baseline (Phase 0 implements standardized `ApiResponse` / `ApiError` envelope, `X-Correlation-Id` propagation, and `/actuator/health`; functional `/api/v1` endpoints are planned for Phases 1–6).

## 1. Base Path & Conventions

- **Base URL:** `http://localhost:8083/api/v1`
- **OpenAPI / Swagger UI (Planned Phase 1):** `/swagger-ui.html`, `/v3/api-docs` via `springdoc-openapi-starter-webmvc-ui:2.5.0`
- **Correlation Header:** `X-Correlation-Id` (validated against `^[A-Za-z0-9_-]{1,64}$`; safely regenerated if missing or malformed)
- **Timestamps:** ISO-8601 UTC strings (e.g., `2026-12-25T04:00:00Z`)

## 2. Standardized Response Envelope (Implemented in Phase 0)

Success response:

```json
{
  "success": true,
  "data": {},
  "error": null,
  "timestamp": "2026-12-25T04:00:00.123456Z",
  "correlationId": "phase0-smoke-check_01"
}
```

Error response (sanitized — never exposes stack traces, SQL errors, or internal paths):

```json
{
  "success": false,
  "data": null,
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Request validation failed",
    "details": [
      { "field": "name", "message": "must not be blank" }
    ]
  },
  "timestamp": "2026-12-25T04:00:00.123456Z",
  "correlationId": "6a2f8f82-2d13-48f0-9b34-7b8e5e6512d1"
}
```

## 3. Planned Endpoint Inventory (`/api/v1`)

| Domain | Endpoints | Target Phase |
|---|---|---|
| Health & Metrics | `GET /actuator/health` *(Implemented)*, `GET /actuator/prometheus` *(Phase 5)* | Phase 0 / 5 |
| Authentication | `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`, `GET /users/me` | Phase 1 |
| Environments | `GET /environments`, `POST /environments`, `GET /environments/{id}`, `GET /environments/{id}/services` | Phase 2 |
| Telemetry Ingestion | `POST /events`, `POST /events/batch`, `GET /events`, `GET /events/{id}` | Phase 2 |
| Detection | `GET /detection-rules`, `POST /detection-rules`, `PATCH /detection-rules/{id}`, `GET /detections`, `GET /detections/{id}` | Phase 4 |
| Monitoring | `GET /services`, `GET /services/{id}/health`, `GET /services/{id}/metrics`, `GET /services/{id}/dependencies` | Phase 5 |
| Incidents | `GET /incidents`, `POST /incidents`, `GET /incidents/{id}`, `PATCH /incidents/{id}/status`, `POST /incidents/{id}/assign`, `POST /incidents/{id}/notes`, `GET /incidents/{id}/timeline` | Phase 6 |
| Playbooks & Response | `GET /playbooks`, `POST /playbooks`, `POST /incidents/{id}/response`, `GET /response-executions/{id}`, `POST /response-executions/{id}/approve` | Phase 6 |
| Audit & Live Stream | `GET /audit-logs`, `GET /notifications/stream` (SSE) | Phase 1 / 6 |
