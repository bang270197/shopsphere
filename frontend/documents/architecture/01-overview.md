# Architecture — overview (frontend)

Source of truth for how `frontend/` is built.

- **Stack:** Next.js (App Router) · React · TypeScript (strict) · Tailwind CSS. Supersedes the earlier React + Vite stub.
- **Shape:** file-based routes under `src/app/` → feature components → a typed data layer that calls the backend API. Server Components by default; add `"use client"` only where interactivity or browser APIs need it.
- **Features:** organised by the backend's bounded contexts (`catalog`, `cart`, `order`, `identity`, …) under `src/features/<name>/`, so a backend module and its UI stay easy to find. Shared UI lives in `src/components/`.
- **State:** local component state by default; server state via the data layer; a shared store only where genuinely cross-cutting (e.g. cart).
- **Styling:** Tailwind utilities; shared design tokens over ad-hoc values.
- **Data:** a typed API client in `src/lib/api/`. Never hardcode response shapes the backend owns; types follow the OpenAPI contract in `../docs/api/`. Base URL comes from `NEXT_PUBLIC_API_BASE_URL`.
- **Env:** only `NEXT_PUBLIC_*` values are readable in the browser and must never hold secrets. Variables are listed in the repo-root `.env.example`.
- **Build & run:** `npm run dev` (dev server on `:3000`), `npm run build`, `npm run lint`, `npm test`.

*Last updated: 2026-12-12 — keep this stamp current in the same edit that changes content.*
