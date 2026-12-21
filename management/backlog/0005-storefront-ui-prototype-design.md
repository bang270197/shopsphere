# Backlog 0005: Storefront UI prototype in Next.js (mock data) — design

**Status:** In Progress (design approved by Owner 2026-12-12: "UI: whatever you judge sensible")  ·  **Priority:** High  ·  **Surfaces:** app  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere Storefront UI

## Context / why
Owner wants to design the UI before building backend features. The prototype is built **directly in `frontend/` (Next.js)** with Vietnamese mock data, so most code is reused when the backend arrives. It must feel like a live, professional Vietnamese marketplace, not a learning demo.

Business facts (Owner): B2C, a single store, many product categories, individual customers, Vietnam market, Vietnamese UI, VND. Customer goals: search products, view product info, manage cart, order, pay, track orders.

## Goals / non-goals / anti-goals
- Goal: clickable end-to-end customer journey on mock data: browse → search → product → cart → checkout → order tracking, plus sign-in/account and a simple admin area.
- **Non-goals (Owner, agreed MVP scope, 2026-12-12): product reviews/ratings submission, returns/exchanges (đổi trả), complaints (khiếu nại) — do not build, offer or imply them.**
- Non-goal: real backend calls, real payments, real auth, real inventory, SEO tuning, performance budgets.
- Anti-goal: anything that reads as a template/demo: lorem ipsum, English UI text, `$` prices, "Coming soon" dead ends on main paths, fake-looking stock photos.

## Approaches considered
- **B (chosen by Owner): build in Next.js with mock data.** Reusable code; slower to iterate on pure look.
- Stitch-first then build: faster look exploration, but extra step and output is not usable code.
- Throwaway HTML: easy to share, all rework later.

## Design (PM's calls — Owner may override)
**Look and feel.** Dense, trustworthy marketplace feel (reference class: large Vietnamese marketplaces, not a boutique). Mobile-first, since most Vietnamese shoppers are on phones. Keep the existing brand (lagoon `#0b7a86` primary, marigold accent); add a red reserved for discounts/sale badges. The `app` agent writes its own design plan per `frontend/documents/frontend-design/guide.md` and shows it before building.

**Vietnamese specifics.** All UI copy Vietnamese with proper diacritics. Prices as `1.250.000₫` via one shared formatter (`Intl.NumberFormat('vi-VN')`), never hand-formatted. Phone: 10 digits. Address: Tỉnh/Thành phố → Quận/Huyện → Phường/Xã (small static list is enough). Payment methods shown: COD, chuyển khoản/QR, ví điện tử, thẻ — all simulated.

**Routes (Vietnamese slugs).** `/` · `/tim-kiem?q=` · `/danh-muc/[slug]` · `/san-pham/[slug]` · `/gio-hang` · `/thanh-toan` · `/don-hang` · `/don-hang/[ma]` · `/dang-nhap` · `/dang-ky` · `/tai-khoan` · `/admin` (products, orders).

**Mock data.** About 40 products across 8 categories (điện thoại & máy tính bảng, laptop, điện tử & âm thanh, gia dụng, thời trang, mẹ & bé, sức khỏe & làm đẹp, sách & văn phòng phẩm), each with price, optional sale price, rating, review count, stock, specs, description, variants where natural. **Images:** no real photos yet; use clean local placeholder artwork per category (no external or unlicensed images). Owner can drop in real images later.

**Data layer seam.** All screens read and write through `src/lib/api/` using a **mock adapter** (in-memory + `localStorage` for cart, orders, session). The TypeScript types of products, cart, orders and users become the **draft API contract** — they are reviewed and pinned before any backend module is built from them. Swapping to the real API changes the adapter, not the screens.

**Other calls.** No i18n library now (Vietnamese only); strings live in components, formatting in shared helpers. Next.js App Router, Server Components by default, client components for cart/checkout/forms. Accessibility floor: keyboard, focus rings, labelled forms, contrast.

## Plan (by phase — one `app` ticket each; Owner reviews each phase in the browser before the next starts)
1. **Foundation + home:** design tokens, header (search, cart badge, account), footer, mega-menu/category nav, product card, VND formatter, mock catalog + adapter, home page (banner, categories, flash sale, suggestions).
2. **Discovery:** search results and category pages (filters: price, brand, rating; sort; pagination), product detail (gallery, variants, specs, add to cart, related).
3. **Buying:** cart (quantity, remove, voucher box), 3-step checkout (address, delivery + payment, review), order success, orders list and tracking timeline.
4. **Account:** sign-in/up, profile, address book, order history, wishlist.
5. **Admin:** dashboard, product list/edit form, order management (status change). Simple, desktop-first.

## Verification (each phase)
`npm run lint`, `npm test` with counts, `npm run build` green; dev server smoke; screenshots at desktop and mobile widths (≥500px headless limit noted) reported with the design plan; PM independently re-runs lint/test.

## Open
- Reference sites the Owner likes or dislikes (not yet given); the agent's design plan will be shown for approval.

## Outcome
<!-- filled post-execution -->
