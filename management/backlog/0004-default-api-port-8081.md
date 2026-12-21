# Backlog 0004: Default backend port 8080 → 8081

**Status:** Done  ·  **Priority:** Medium  ·  **Surfaces:** java-api, app  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere MVP (phase 1: skeletons)

## Context
Port 8080 is occupied on the Owner's machine (PID 5484). Owner asked to move the default to 8081 (2026-12-12). `../projects/shopsphere/.env.example` was already changed by the PM (`SERVER_PORT=8081`, `NEXT_PUBLIC_API_BASE_URL=http://localhost:8081/api`) — it is the contract; do not edit it. **Auto-persisted:** No — Owner decided; contract change (published port/URL).

## Plan
- java-api (`backend/`): default `SERVER_PORT` in `application.yml` → 8081; update `README.md` and `documents/architecture/01-overview.md` mentions of 8080 (keep the "check port is free" note, but 8081).
- app (`frontend/`): `DEFAULT_API_BASE_URL` → `http://localhost:8081/api` in `src/lib/api/client.ts`; update `client.test.ts` and `README.md`.
- Out of scope: Nginx/Docker (not built yet), anything else.

## Verification
backend: `./mvnw verify` green with counts, app started in `dev` on its default port and `curl http://localhost:8081/actuator/health` → UP. frontend: `npm run lint`, `npm test` (counts), `npm run build` green. `grep -rn 8080` over your surface shows no stale default.

## Outcome
- Files changed: backend `application.yml` (`${SERVER_PORT:8081}`), `backend/README.md`, `backend/documents/architecture/01-overview.md`; frontend `src/lib/api/client.ts`, `client.test.ts`, `README.md`; `.env.example` (PM).
- Verified via (agents): backend `verify` green, app run in `dev` on default port, `curl localhost:8081/actuator/health` → `{"status":"UP"}`, container removed; frontend lint clean, 4/4 tests, `next build` green; no `8080` left in either surface.
- Verified via (PM, independent): backend `mvnw verify` exit 0 with 15 tests; frontend `npm run lint` exit 0, `npm test` 4 passed; `SERVER_PORT:8081` present; grep of frontend shows only 8081. PM did not re-run the dev-server smoke or `next build`.
- Harness delta: PowerShell is the reliable shell for node/Maven tools on this machine; JAVA_HOME fixed at User scope (JDK 21), so the per-command workaround is no longer needed once terminals are reopened.
