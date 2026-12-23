# ADR 0002: Monorepo `projects/shopsphere/` replaces separate `java-api` and `app` projects

**Status:** Accepted — một phần được thay bởi [ADR 0014](0014-management-lives-in-the-product-repo.md) (vị trí của `management/` và bố cục thư mục)
**Date:** 2026-12-12
**Owner:** <the Owner>

## Context

The workspace shipped two example stub projects, `projects/java-api` and `projects/app`. The Owner's repository description (`mota..md`) asks for one monorepo with `backend/`, `frontend/`, `infrastructure/` and `docs/`. The `management/` hub must stay, because the board, playbook and agent definitions live there.

## Decision

One monorepo at `projects/shopsphere/`:

```
projects/shopsphere/
├── backend/          Spring Boot (owned by agent `java-api`)
├── frontend/         Next.js + TypeScript (owned by agent `app`)
├── infrastructure/   docker/ + nginx/ (owned by `ops`)
├── docs/             architecture/ adr/ domain/ api/
└── .gitignore .editorconfig .env.example README.md
```

- Each agent's `documents/` ("its law") moved to `backend/documents/` and `frontend/documents/`.
- Agent **names stay `java-api` and `app`** (only their paths and descriptions change), so the generated harness files do not churn.
- `docs/adr/` in the monorepo is for the *product's* architecture decisions; this `management/decisions/` folder stays the home for decisions about the workspace and operating model.

## Alternatives considered

- **Keep `projects/java-api` + `projects/app` as separate projects:** matches the template but contradicts the Owner's target layout and splits one product across two folders.
- **Rename agents to `backend` / `frontend`:** cleaner names, but rewrites every generated file for no functional gain. Can be done later as its own change.
- **Put the monorepo beside `management/`:** the agents' relative paths and the workspace contract both assume `../projects/`.

## Consequences

- One PR can change backend and frontend together; CI can be central.
- The old stub folders were removed (they held only README stubs).
- `ops` now owns `infrastructure/` for local Docker/Nginx config as well; production deploys remain hard-gated on the Owner.
