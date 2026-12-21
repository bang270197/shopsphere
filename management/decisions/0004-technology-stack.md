# ADR 0004: Technology stack

**Status:** Accepted
**Date:** 2026-12-12
**Owner:** <the Owner>

## Context

The Owner chose the stack. The `app` stub documented React · Vite · Tailwind, which conflicts with the Owner's choice of Next.js.

## Decision

| Layer | Choice |
|---|---|
| Frontend | Next.js (App Router) · React · TypeScript · Tailwind CSS |
| Backend | Java 21 · Spring Boot 3 · Maven · Spring Data JPA |
| Database | PostgreSQL, schema managed by Flyway; one database, one schema per module |
| Deployment | Docker Compose · Nginx reverse proxy · HTTPS |
| Auth | Stateless JWT (Spring Security) |

- **Nginx** routes `/` to Next.js and `/api` to the backend.
- **HTTPS:** local dev uses a self-signed or `mkcert` certificate (never committed); Let's Encrypt with a real domain is a later, `ops`-gated step.
- Tailwind and JWT are the PM's calls, taken from the template and common practice; the Owner may override.

## Alternatives considered

- **Keep React + Vite:** simpler client-only app, but loses server rendering for SEO on product pages.
- **Session cookies instead of JWT:** simpler for a monolith, but JWT keeps the later microservice split straightforward.

## Consequences

- `frontend/documents/` was updated to Next.js; the Vite stub is gone.
- A real domain and server are needed before production HTTPS.
