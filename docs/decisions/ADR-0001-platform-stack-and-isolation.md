# ADR-0001: Platform Stack, Compatibility Baseline, and Project Isolation

- **Status:** Accepted (Phase 0)
- **Date:** 2026-12-25

## Context

SentinelOps requires Java 21, a stable Spring Boot 3.x release, Oracle Database XE 21c (`XEPDB1`), Flyway Oracle support, RabbitMQ, Redis, OpenTelemetry, Prometheus/Grafana/Loki, and strict isolation from existing local projects on the developer workstation.

## Inspection Findings

1. Existing projects on Desktop (`EcoShare-AI`, `ENTERPRISE ORDER & INVENTORY MANAGEMENT PLATFORM`, `farm`, `Portfolio`, `springbootweb1`, `PAYFLOW`, etc.) reside in sibling folders. `SentinelOps/` is an empty, isolated folder outside any existing Git repository.
2. Global `mvn` is not on `PATH`, while Apache Maven `3.9.12` is cached in `~/.m2/wrapper/dists`.
3. Local `.m2` cache already contains aligned Spring Boot `3.3.4` dependencies alongside `ojdbc11:21.9.0.0`, `flyway-core:10.10.0`, `springdoc-openapi-starter-webmvc-ui:2.5.0`, and `jjwt:0.12.6`.
4. Neither Docker Desktop / WSL 2 nor Oracle Database XE 21c (`XEPDB1`) is currently installed on the host (only Oracle 10g XE `10.2.0` is present).

## Decisions

1. **Isolated Git Repository & Package Namespace:** Initialize Git solely inside `SentinelOps/` with root package `com.sentinelops` and planned dedicated Oracle schema `SENTINELOPS_APP` on `XEPDB1`.
2. **Spring Boot `3.3.4` + Maven Wrapper `3.9.12`:** Standardize on Spring Boot `3.3.4` BOM (`Hibernate 6.5.3.Final`, `Flyway 10.10.0`, `ojdbc11 21.9.0.0`, `Micrometer 1.13.4`, `OpenTelemetry 1.37.0`, `Spring AMQP 3.1.7`, `Testcontainers 1.19.8`) paired with `springdoc-openapi-starter-webmvc-ui:2.5.0` and `jjwt:0.12.6`. Use Maven Wrapper (`./mvnw` / `mvnw.cmd`) so builds require zero global environment changes.
3. **Strict Phased Activation of Dependencies:** Phase 0 keeps `pom.xml` scoped to `web`, `actuator`, `validation`, and `test` so the skeleton compiles and passes tests honestly without faking Oracle via H2 or disabling Hibernate schema validation. Oracle/JPA/Flyway/Security activate in Phase 1 once `XEPDB1` is provisioned.
4. **Enforced Module Boundaries:** `com.sentinelops.shared.*` may never import domain packages, verified automatically in `ModuleBoundaryTest`.

## Consequences

- Phase 0 delivers a verified, tested, isolated baseline immediately.
- Phase 1 requires the developer to provision Docker Desktop / Oracle XE 21c (`XEPDB1`) (and allow Maven dependency resolution for `flyway-database-oracle` and `spring-boot-starter-*` extras).
