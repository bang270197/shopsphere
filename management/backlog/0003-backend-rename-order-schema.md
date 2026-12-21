# Backlog 0003: Rename Postgres schema `order` to `orders`

**Status:** Done  ·  **Priority:** Medium  ·  **Surfaces:** java-api  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere MVP (phase 1: skeletons)

## Context
`order` is a reserved SQL word and forces quoting everywhere (found in 0001). Owner decided (option A, 2026-12-12): schema becomes `orders`. The Java package stays `com.shopsphere.order`. **Auto-persisted:** No — Owner decided; contract change (DB schema).

## Plan
- java-api: in `../projects/shopsphere/backend`, change the module schema name `order` → `orders` in `V1__create_module_schemas.sql` (V1 was only ever applied to throwaway Docker/Testcontainers databases, never persisted — edit in place rather than adding V2, and say so in your report), in any config/test that references it, and in `documents/architecture/01-overview.md` (remove the "always quote `order`" note; state schema `orders`).
- Out of scope: renaming the Java package, other schemas, any business code.

## Verification
`./mvnw verify` green with counts; integration test asserts the six schemas incl. `orders` exist on real Postgres; no remaining reference to a quoted `"order"` schema (`grep`).

## Outcome
- Files changed: `backend/src/main/resources/db/migration/V1__create_module_schemas.sql` (schema `orders`), `ApplicationIntegrationTest.java` (asserts `orders`), `backend/README.md`, `backend/documents/architecture/01-overview.md`.
- Verified via (agent): `.\mvnw.cmd -B verify` BUILD SUCCESS, 15 tests, 0 failures; Testcontainers Postgres 16 asserts the six schemas incl. `orders`.
- Verified via (PM, independent): `mvnw verify` exit 0; surefire 3+5+4+3 = 15 tests, 0 fail/err/skip; V1 SQL creates `orders`.
- Note: V1 was edited in place (never applied to a persisted DB). Any database that already ran the old V1 would hit a Flyway checksum mismatch — recreate it. This is the one sanctioned exception to "never edit an applied migration".
- Harness delta: None.
