# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

- **pom.xml dependencies are frozen. Any change needs a CHG ticket.**
- Test: `./mvnw test` (one test: `-Dtest=Class#method`) and `npm test` (one file: `npx jest <file>`); report both counts when done.
- Run: `docker compose up -d db` then `./mvnw spring-boot:run` (http://localhost:8080), or set `SPRING_PROFILES_ACTIVE=demo` for in-memory H2 with no Docker.
- "Today" is pinned to 2026-09-21 (`ops.today`, `ClockConfig`): always use the injected `Clock`. Tests run on the `demo` profile, so SQL must work on both H2 and PostgreSQL.
- Backend: controllers → `DateRange.resolve` → repositories with plain SQL (Spring JDBC + Flyway, no JPA). The seed comes from `tools/make_seed.py`; never hand-edit `V2__seed.sql`.
- Frontend: vanilla JS in `src/main/resources/static/`, logic in `initApp(document, fetchImpl)`; register every new element id in `REGISTERED_IDS` in `src/test/javascript/setup/loadApp.js`. Ticket files in `docs/tickets/` win over chat.
