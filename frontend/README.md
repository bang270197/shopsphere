# ShopSphere frontend

Next.js (App Router) · React · TypeScript (strict) · Tailwind CSS v4. See `documents/` for architecture and conventions.

## Setup

```bash
npm install
```

Browser-visible config (optional; defaults shown). Names come from `../.env.example`:

```
NEXT_PUBLIC_API_BASE_URL=http://localhost:8080/api
NEXT_PUBLIC_SITE_URL=http://localhost:3000
```

Put overrides in `frontend/.env.local`. Never put secrets in `NEXT_PUBLIC_*` values.

## Commands

| Command | What it does |
|---|---|
| `npm run dev` | Dev server on http://localhost:3000 |
| `npm run build` | Production build |
| `npm start` | Serve the production build on :3000 |
| `npm run lint` | ESLint |
| `npm test` | Vitest (jsdom + Testing Library) |

Note: `next/font/google` downloads fonts at build time, so the first build needs internet access.

## Layout

```
src/app/              routes and layout
src/components/       shared UI
src/features/<name>/  catalog, cart, order, identity (placeholders)
src/lib/api/          typed fetch client and ApiError ({code,message,details})
```
