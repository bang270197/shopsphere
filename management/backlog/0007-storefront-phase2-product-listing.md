# Backlog 0007: Storefront phase 2a — product listing, category browsing, search

**Status:** Done (Owner duyệt 2026-12-22)  ·  **Priority:** High  ·  **Surfaces:** app  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere Storefront UI (phase 2 of 5; design = ticket 0005). Product detail page is phase 2b (separate ticket, requirements not yet given).

## Context
Owner's requirements for the product list (2026-12-12). Builds on the mock catalog and adapter from 0006. **Auto-persisted:** No — Owner supplied the requirements.

## Requirements (Owner)
Customers can:
- View a product list.
- Browse products by category.
- Search products.
- Filter by **category, price range, and availability** (còn hàng / hết hàng).
- Sort by **price** (low→high, high→low), **popularity**, and **newest**.
- See each product's **image, name, price, and stock status**.
- **Paginate or load more.**

## PM calls (Owner may override)
- Routes: `/danh-muc/[slug]` (category page) and `/tim-kiem?q=` (search results) share one listing component.
- **All filter, sort and page state lives in the URL query string** (shareable, back-button safe), e.g. `?gia_min=&gia_max=&con_hang=1&sap_xep=gia-tang&trang=2`.
- Filters: category (subcategories on a category page, a category facet on search), price range (min/max inputs plus a few quick ranges in VND), availability toggle. Desktop: left sidebar; mobile: bottom-sheet/drawer opened by a "Bộ lọc" button, with active filters shown as removable chips and a "Xóa bộ lọc" action.
- Sort options (Vietnamese labels): Phổ biến, Mới nhất, Giá thấp đến cao, Giá cao đến thấp. "Popularity" = units sold count in mock data.
- Paging: **"Xem thêm" load-more button** (mobile-friendly) that also writes `trang` to the URL; shows "Đang hiển thị X / Y sản phẩm". Page size 12.
- Search matches name, brand and category (case- and diacritic-insensitive, so "dien thoai" finds "Điện thoại"); empty result shows a helpful state with suggestions and category shortcuts.
- Product card: image, name (2-line clamp), price, sale price + discount badge, rating, sold count, stock status ("Còn hàng", "Sắp hết hàng" when low, "Hết hàng" with muted card and no add-to-cart). Clicking goes to `/san-pham/[slug]` (placeholder page until phase 2b).
- Breadcrumb on category pages; result count; skeleton loading states.

## Plan
- app: design plan first (extend 0006's tokens), then build; add tests for filter/sort/search logic (pure functions in the mock adapter) and URL-state parsing. Use the adapter: `listProducts({ q, category, priceMin, priceMax, inStock, sort, page, pageSize })` returning `{ items, total }` — this signature is a **draft API contract**; flag in your report anything you had to change.
- Out of scope: product detail page, cart, backend calls.

## Verification
`npm run lint`, `npm test` (counts), `npm run build`; dev smoke on `/danh-muc/<slug>` and `/tim-kiem?q=`; screenshots at desktop and ~500px (including filter drawer open and an empty-result state); PM re-runs lint/test.

## Outcome
- Files changed: `frontend/src/` — `lib/models/catalog.ts` (ProductQuery/Sort/Availability/Facets), `lib/api/catalog.ts` (`queryProducts`, filtered `listProducts`, `getProductFacets`), `lib/slug.ts` (`foldText`), real `/danh-muc/[slug]` and `/tim-kiem` pages + loading states, `features/catalog/listing-url.ts`, `features/catalog/listing/*` (ProductListing, FilterPanel, FilterDrawer, ActiveFilters, SortBar, LoadMore, ListingEmpty), Breadcrumb, ListingSkeleton, tests, `vitest.setup.ts` (`afterEach(cleanup)`).
- Verified via (agent): `tsc --noEmit` 0; lint clean; 55 tests / 9 files; `next build` 22 pages; dev smoke 200 on category, search (empty/with query/no results/price filter); CDP screenshots 1366/500/390px incl. filter drawer, chips, empty state; no horizontal overflow.
- Verified via (PM, independent): lint exit 0; `npm test` 9 files / 55 passed; `npm run build` exit 0. PM did not view screenshots or run dev server.
- **Contract (draft API) as built** — `listProducts({ q?, categorySlug?, subcategorySlug?, priceMin?, priceMax?, availability?: "in-stock"|"out-of-stock", sort?: popular|newest|price-asc|price-desc, offset?, limit?, featuredOnly?, flashSaleOnly? })` → `{ items, total }`; `getProductFacets(query)` → counts per category/subcategory. Price range is inclusive on the effective (sale) price. URL params: `q`, `danh_muc`, `nhom`, `gia_min`, `gia_max`, `tinh_trang=con-hang|het-hang`, `sap_xep=pho-bien|moi-nhat|gia-tang|gia-giam`, `trang` (page N → offset 0, limit N×12). Differs from the ticket draft (`inStock`/`page`/`pageSize`) — PM accepts as the working draft; to be pinned before backend work.
- Known issue: unknown slugs return HTTP 200 with the not-found UI in dev because streaming `loading.tsx` flushes before `notFound()`; to re-check with a production build/SEO later.
- Notes: load-more is a server-rendered link to `?trang=N+1`; search has no relevance sort (default "Phổ biến"); all query words must match.
- Harness delta: Vitest needs `afterEach(cleanup)` (no globals) — now in `vitest.setup.ts`; documented below.
