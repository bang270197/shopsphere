# Backlog 0001: Backend skeleton — Spring Boot Modular Monolith

**Status:** Done  ·  **Priority:** High  ·  **Surfaces:** java-api  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere MVP (phase 1: skeletons)

## Context / problem
`projects/shopsphere/backend/` holds only `documents/`. We need a runnable Spring Boot application with the module structure and boundary rules from ADR 0003, so feature tickets can land on a solid base.
**Auto-persisted:** No — Owner approved ("ok triển khai", 2026-12-12), ADRs 0002–0004.

## Goal & non-goals
- Goal: a building, tested, runnable Modular Monolith skeleton. No business features.
- Non-goal: any business endpoint/entity (catalog, cart, … come in later tickets), API gateway, message broker, microservice split, Dockerfile/Compose/Nginx (ops ticket), frontend.

## Plan
1. **java-api:** read `backend/documents/` first (law), then in `../projects/shopsphere/backend`:
   - Maven project with the Maven Wrapper (`mvnw`), Java 21, Spring Boot 3.x (latest stable 3.x), group `com.shopsphere`. Dependencies: web, validation, data-jpa, security, actuator, postgresql, flyway (+ flyway-database-postgresql), test + Testcontainers (Postgres).
   - Packages `com.shopsphere.<module>` for `identity`, `catalog`, `cart`, `order`, `inventory`, `payment` — each with an `api` package (public surface) and the internal sub-packages from `documents/architecture/01-overview.md`; a `package-info.java` or marker is enough, **no business logic**. Plus `com.shopsphere.common` (global `@RestControllerAdvice` with the typed error body, base security config).
   - Flyway baseline `V1__create_module_schemas.sql` creating one schema per module. `ddl-auto=validate`.
   - `application.yml` with `dev`/`test`/`prod` profiles, reading the env vars in `../.env.example` (service port 8080, `/api` prefix for future controllers). In `prod`, fail startup if `JWT_SECRET` or the DB password equals `CHANGE_ME_LOCAL_ONLY`.
   - Security: stateless; `/actuator/health` open; everything else denied for now (default-deny is fine at this stage).
   - A module-boundary test (Spring Modulith verification or ArchUnit) that fails the build when a module touches another module's internals.
   - `backend/README.md`: how to build, test and run.
   - Add `backend/.gitkeep`-style files only where needed; do not touch `.gitignore`.
- Out of scope: anything not listed. Report observations to the PM.

## Contract (pin before parallel work)
- Backend listens on `:8080`; `GET /actuator/health` is the smoke endpoint; future REST lives under `/api`.
- Env var names exactly as in `../projects/shopsphere/.env.example`; if one must change, flag it — don't edit the file.
- Error body shape: `{ "code", "message", "details" }`.

## Verification (evidence bar)
`./mvnw verify` green with test counts; app started with the `dev` profile against a real Postgres (Docker or Testcontainers) and `curl http://localhost:8080/actuator/health` returns `UP`; prod-profile refusal with the placeholder secret demonstrated; boundary test shown failing on a deliberate violation (then reverted).

## Outcome
- Files changed: Spring Boot 3.5.16 / Java 21 app under `projects/shopsphere/backend/` — `pom.xml`, Maven Wrapper, 3 profile configs, `V1__create_module_schemas.sql`, six module packages (`api/controller/service/repository/domain/dto`, `package-info` only), `common/{error,config,security}`, 4 test classes, README.
- Verified via (agent): `./mvnw -B verify` BUILD SUCCESS; Tests 15 run / 0 failures / 0 errors / 0 skipped; real Postgres 16 (Testcontainers + Docker); `dev` run: `/actuator/health` 200 `UP`, `/api/anything` 401 with typed error body; Flyway V1 applied, six schemas present; prod profile refuses start when `JWT_SECRET` or DB password is `CHANGE_ME_LOCAL_ONLY` or unset; boundary test shown failing on a deliberate violation, then reverted.
- Verified via (PM, independent): `.\mvnw.cmd -B -q verify` exit 0; surefire XML: ApplicationIntegrationTest 3, ProductionSecretsGuardTest 5, GlobalExceptionHandlerTest 4, ModuleBoundaryTest 3 — 15 total, 0 errors/failures/skipped; no leftover `Tmp*` violation classes. ERROR log lines in the build output come from the deliberate exception test. PM did not re-run the dev server or prod-refusal runs.
- Environment findings: (1) something unrelated (PID 5484) listens on :8080, so the contract port is taken on this machine; the agent smoked on :8090. (2) `JAVA_HOME` is broken (points at a JDK 17 installer .exe); JDK 21 is at `C:\Program Files\Java\jdk-21.0.12.1` — must be set per command or fixed system-wide.
- PM calls on contract questions (Owner may override): `details` is `Map<String,Object>`, empty by default; controllers declare paths without `/api` and `ApiPrefixConfig` adds it; 401/403 use the typed error body; only a module's `api` package is public across modules (its own `dto` is internal); ArchUnit chosen over Spring Modulith; Spring Boot 3.5.16 kept (Boot 4.x exists, not adopted). These are now written into `backend/documents/architecture/01-overview.md`.
- Owner decided 2026-12-12: rename schema to `orders` (option A) — done in ticket 0003. Owner also accepted the PM's contract calls above. Closed.
- Harness delta: agent's claim that `agents/java-api.md` still pointed at the old path was stale — paths were already updated before delegation. Real lessons: brief agents with the machine's gotchas (JAVA_HOME, busy ports; PowerShell for node tools); verification checklist should check target port free and JAVA_HOME valid.
