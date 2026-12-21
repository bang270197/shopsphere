# Backlog Tracker

**Lanes:** `Open` = PM/agents can act now · `Awaiting Owner` = built/decided, needs the Owner's commit / deploy / review / decision (NOT open work) · `Epics` = multi-ticket initiatives, check before opening a sibling · `Closed`.

> Before opening a new ticket: scan **Open + Awaiting Owner + Epics** for the same surface/feature. If a related one exists, extend it or add a phase — don't open a sibling. (pm-playbook → "Scoping discipline".)
>
> Derive the next ID from the folder (`ls backlog/ | grep -E '^[0-9]{4}' | sort | tail -1` — the grep skips this file), not from this file — it is hand-maintained and lags.

## Open — needs work

| ID | Title | Priority | Status | Agents |
|----|-------|----------|--------|--------|

## Awaiting Owner — commit / deploy / review / decision

*Built or decided; not PM/agent-actionable.*

| ID | Title | Waiting on | Detail |
|----|-------|-----------|--------|
| [0006](0006-storefront-phase1-foundation-home.md) | Storefront phase 1 — foundation + home page | Owner's visual review (run `npm run dev` in `frontend`), then commit | Built; lint, 30 tests, build green |
| [0007](0007-storefront-phase2-product-listing.md) | Storefront phase 2a — product listing, categories, search | Owner's visual review, then commit | Built; lint, 55 tests, build green |
| [0008](0008-storefront-phase2b-product-detail.md) | Storefront phase 2b — product detail page | Owner's visual review, then commit | Built; lint, 85 tests, build green |
| [0009](0009-storefront-phase3a-cart-page.md) | Storefront phase 3a — cart page | Owner's visual review, then commit | Built; lint, 123 tests, build green |
| [0010](0010-storefront-phase3b-checkout.md) | Storefront phase 3b — checkout, order engine, COD | Owner's visual review, then commit | Built; lint, 352 tests, build green; tamper-proof snapshot verified |
| [0023](0023-admin-staff-permissions.md) | Admin — staff accounts, roles and permissions | Owner's visual review, then commit | Built; lint, 1377 tests, build green |
| [0022](0022-admin-fulfilment.md) | Admin — fulfilment (prepare, hand over, deliver, complete) | Owner's visual review, then commit | Built; lint, 1290 tests, build green |
| [0021](0021-admin-orders.md) | Admin — order management | Owner's visual review, then commit | Built; lint, 1198 tests, build green |
| [0020](0020-admin-inventory.md) | Admin — inventory (on-hand/reserved/available, adjustments, holds) | Owner's visual review, then commit | Built; lint, 1076 tests, build green |
| [0019](0019-admin-products.md) | Admin — product management (SKU, variants, images, hide) | Owner's visual review, then commit | Built; lint, 1037 tests, build green |
| [0018](0018-admin-categories.md) | Admin — category management | Owner's visual review, then commit | Built; lint, 929 tests, build green |
| [0017](0017-admin-foundation-dashboard.md) | Admin foundation — staff sign-in, roles/permissions, shell, dashboard | Owner's visual review, then commit | Built; lint, 877 tests, build green |
| [0016](0016-storefront-mvp-scope-hygiene.md) | Storefront — MVP scope hygiene (no ratings/returns wording) | Owner's visual review, then commit | Built; lint, 765 tests, build green |
| [0015](0015-storefront-order-tracking.md) | Storefront — order tracking screen | Owner's visual review, then commit | Built; lint, 761 tests, build green |
| [0014](0014-storefront-order-detail.md) | Storefront — order detail page | Owner's visual review, then commit | Built; lint, 713 tests, build green |
| [0013](0013-storefront-phase5-order-list.md) | Storefront — customer order list | Owner's visual review, then commit | Built; lint, 644 tests, build green |
| [0012](0012-storefront-phase4-customer-account.md) | Storefront phase 4 — customer account | Owner's visual review, then commit | Built; lint, 582 tests, build green |
| [0011](0011-storefront-phase3c-payment-results.md) | Storefront phase 3c — ten order states, mock gateway, state gallery | Owner's visual review (gallery: `/dev/trang-thai-don-hang` in dev), then commit | Built; lint, 434 tests, build green; production 404 for dev tools verified |

## Epics

Multi-ticket initiatives. **Before opening a new related ticket, attach it here as a phase instead of spawning a loose sibling.**

### ShopSphere MVP

Phases: **1 skeletons** (0001 backend, 0002 frontend) → 2 infrastructure (Docker Compose, Nginx, HTTPS; `ops`) → 3 MVP modules (identity, catalog, cart, order, inventory, payment + their pages) → 4 split microservices. MVP scope is still to be confirmed by the Owner.

| ID | Title | Lane |
|----|-------|------|
| 0001 | Backend skeleton | Closed |
| 0002 | Frontend skeleton | Closed |
| 0003 | Rename schema `order` → `orders` | Closed |
| 0004 | Default API port 8081 | Closed |

### ShopSphere Storefront UI

Customer-facing prototype on mock data, built in `frontend/`; the mock types become the draft API contract. Phases: 1 foundation + home → 2 discovery → 3 buying → 4 account → 5 admin. Design: ticket 0005.

| ID | Title | Lane |
|----|-------|------|
| 0005 | Design + phase plan | Open (approved) |
| 0006 | Phase 1 — foundation + home | Awaiting Owner |
| 0007 | Phase 2a — product listing, categories, search | Awaiting Owner |
| 0008 | Phase 2b — product detail page | Awaiting Owner |
| 0009 | Phase 3a — cart page | Awaiting Owner |
| 0010 | Phase 3b — checkout, order model, state machine, COD | Awaiting Owner |
| 0011 | Phase 3c — ten order states, mock gateway, state gallery | Awaiting Owner |
| 0012 | Phase 4 — customer account | Awaiting Owner |
| 0013 | Order list (`/don-hang`) | Awaiting Owner |
| 0014 | Order detail (`/don-hang/[ma]`) | Awaiting Owner |
| 0015 | Order tracking (`/don-hang/[ma]/theo-doi`) | Awaiting Owner |
| 0016 | MVP scope hygiene | Awaiting Owner |

### ShopSphere Admin

Back-office on the same mock adapter, under `/admin/**`: 0017 foundation + dashboard → 0018 categories → 0019 products → 0020 inventory → 0021 orders → 0022 fulfilment → 0023 staff & permissions. All gated by permissions defined in 0017.

| ID | Title | Lane |
|----|-------|------|
| 0017–0023 | see Open lane | Open |

## Closed

| ID | Title | Closed |
|----|-------|--------|
| [0001](0001-backend-modular-monolith-skeleton.md) | Backend skeleton — Spring Boot Modular Monolith | 2026-12-12 |
| [0002](0002-frontend-nextjs-skeleton.md) | Frontend skeleton — Next.js + TypeScript + Tailwind | 2026-12-12 |
| [0003](0003-backend-rename-order-schema.md) | Rename Postgres schema `order` → `orders` | 2026-12-12 |
| [0004](0004-default-api-port-8081.md) | Default backend port 8080 → 8081 | 2026-12-12 |
