# SentinelOps Testing Strategy & Verification Log

## 1. Test Categories (Target Full Platform)

1. **Baseline & Architecture Tests (Phase 0 — Active):** Spring Boot context boot, Actuator health probe, default port/error/UTC config checks, `X-Correlation-Id` sanitization, standardized `GlobalExceptionHandler` error formatting, and `ModuleBoundaryTest` verifying package layout and shared-layer isolation.
2. **Security Tests (Phases 1, 2, 6):** Unauthenticated denial, RBAC enforcement across all 5 roles, expired/tampered JWT rejection, refresh token rotation & reuse revocation, input validation, rate limiting, and sensitive-data redaction.
3. **Detection & Correlation Tests (Phases 4–5):** Brute-force, password spraying, privilege escalation, request spike, IP threat-intel matching, threshold boundaries, duplicate suppression, and false-positive regressions.
4. **Incident & Response Tests (Phase 6):** State machine valid/invalid transitions, duplicate incident prevention, invalid target rejection, human approval gates, execution timeouts, and recovery verification.
5. **Reliability & Concurrency Tests (Phases 3, 6, 8):** RabbitMQ/Redis/Oracle failure handling, duplicate delivery idempotency, retry exhaustion & DLQ routing, concurrent event ingestion, concurrent incident updates, and concurrent response approvals.
6. **Frontend Tests (Phase 8):** API integration, loading/error/empty states, and SSE live updates.

## 2. How to Run Tests

### Phase 0 Backend Tests (Currently Runnable)

```powershell
cd backend
.\mvnw.cmd test -o
```

*(Omit `-o` once network resolution of Maven Central is needed in Phase 1+.)*

## 3. Observed Test Execution History

- **Phase 0 (`2026-12-25`):**
  - Initial `.\mvnw.cmd test -o` stalled in Surefire due to Java 21 ByteBuddy dynamic self-attach pipe restrictions in the sandbox (`could not open (5) pipe \\.\pipe\javatool-...`). Fixed in `backend/pom.xml` by passing explicit `-javaagent` for `byte-buddy-agent:1.14.19` in `maven-surefire-plugin`, and fixed the raw `Map` warning in `SentinelOpsApplicationTests`.
  - `.\mvnw.cmd clean test -o`: **BUILD SUCCESS** — `Tests run: 8, Failures: 0, Errors: 0, Skipped: 0` (`ModuleBoundaryTest`: 2, `SentinelOpsApplicationTests`: 3, `GlobalExceptionHandlerTest`: 3).
  - `.\mvnw.cmd package -o`: **BUILD SUCCESS** — `Tests run: 8, Failures: 0, Errors: 0, Skipped: 0`, packaged `backend/target/sentinelops-backend-0.1.0-SNAPSHOT.jar`.
  - Live port `8083` smoke verification: started packaged JAR on port `8083`, `GET http://localhost:8083/actuator/health` returned `HTTP 200` (`{"status":"UP","groups":["liveness","readiness"]}`) and echoed `X-Correlation-Id`.
  - Oracle & Flyway integration tests: **Not run / Blocked** (Oracle XE 21c `XEPDB1` is not available on host; only Oracle 10g XE `10.2.0.1.0` is installed).
  - Docker / Redis / RabbitMQ reliability tests: **Not run / Blocked** (Docker Desktop / WSL 2, Redis, and RabbitMQ are not installed on host).
