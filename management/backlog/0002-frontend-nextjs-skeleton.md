# Backlog 0002: Frontend skeleton — Next.js + TypeScript + Tailwind

**Status:** Done  ·  **Priority:** High  ·  **Surfaces:** app  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere MVP (phase 1: skeletons)

## Context / problem
`projects/shopsphere/frontend/` holds only `documents/`. We need a runnable Next.js app with the structure from ADR 0004 and a typed API-client seam, so storefront tickets can land on a solid base.
**Auto-persisted:** No — Owner approved ("ok triển khai", 2026-12-12), ADRs 0002–0004.

## Goal & non-goals
- Goal: a building, linted, tested, runnable storefront shell. No real data.
- Non-goal: real product/cart/order pages, auth flows, calling endpoints that don't exist yet, Dockerfile/Nginx (ops ticket), any backend change.

## Plan
1. **app:** read `frontend/documents/` first (law), including `frontend-design/guide.md` for the visual work, then in `../projects/shopsphere/frontend`:
   - Next.js (latest stable, App Router, `src/` dir) with TypeScript `strict`, ESLint, Tailwind CSS; npm as package manager.
   - Structure: `src/app/` (layout, home page), `src/components/` (shared UI), `src/features/<catalog|cart|order|identity>/` (empty placeholders), `src/lib/api/` (typed fetch client reading `NEXT_PUBLIC_API_BASE_URL`, default `http://localhost:8080/api`; error type matching `{code,message,details}`).
   - A minimal but deliberately designed storefront shell: header (logo, nav placeholders for Products / Cart / Account), a home page with a hero and an empty "featured products" section, and a footer. Follow the design guide: write the short design plan (tokens, layout idea) and put design tokens in the Tailwind config / CSS variables, not literals.
   - One test (Vitest or Jest + Testing Library) proving the shell renders; `npm test` script.
   - Scripts: `dev` (`:3000`), `build`, `start`, `lint`, `test`.
   - `frontend/README.md`: how to install, run, build, test.
   - Do not touch `.gitignore`, `.env.example` or `docs/`.
- Out of scope: anything not listed. Report observations to the PM.

## Contract (pin before parallel work)
- Dev server `:3000`. Only `NEXT_PUBLIC_API_BASE_URL` and `NEXT_PUBLIC_SITE_URL` from `../projects/shopsphere/.env.example` are browser-visible; no secrets in `NEXT_PUBLIC_*`.
- Backend base path will be `/api`; error body `{code,message,details}`. You consume these shapes, you don't define them.

## Verification (evidence bar)
`npm run build` green; `npm run lint` clean; `npm test` green with counts; `npm run dev` started and the home page fetched (HTTP 200) with the rendered header/hero/footer observed; screenshot or DOM check reported with the design plan.

## Outcome
- Files changed: Next.js 16.5.1 app under `projects/shopsphere/frontend/` (config, `src/app`, `src/components`, `src/lib/api`, `src/features/*` placeholders, 2 test files, README).
- Verified via (agent): `npm run lint` clean; `npm test` 4 passed / 0 failed (2 files); `npm run build` compiled, routes `/` and `/_not-found`; `npm run dev` GET / returned 200 with header, hero, featured empty state, footer; headless-Chrome screenshots at 1280px and 500px.
- Verified via (PM, independent): `npm run lint` clean; `npm test` Tests 4 passed (4); no stray `frontend/AGENTS.md`. Build and screenshots not re-run by the PM.
- Not verified: true 390px width (tool minimum ~500px); browser console not read; `agentRules:false` suppression of the generated `AGENTS.md` unconfirmed.
- Design plan: tokens in Tailwind `@theme` (ink, lagoon, marigold, mist…), Bricolage Grotesque + Figtree, orbiting-circles hero echoing the logo, reduced-motion respected.
- Follow-ups: (1) `next build` downloads Google Fonts, so the Dockerfile ticket must use `next/font/local` or a networked build stage. (2) Nav items are inert `aria-disabled` spans until routes exist. (3) `frontend/documents/coding-conventions.md` is still a stub and names no test runner (Vitest was chosen). (4) `docs/api/` referenced by the architecture doc is still empty.
- Harness delta: on this Windows setup use PowerShell for npm (Git Bash `npx` fails with `"node" is not recognized`); add that to the frontend agent notes. Awaiting Owner = review the shell visually, then close.
- Owner reviewed the layout 2026-12-12: OK; further visual changes will be made incrementally as new tickets. Closed. (Default API URL later moved to :8081 in ticket 0004.)
