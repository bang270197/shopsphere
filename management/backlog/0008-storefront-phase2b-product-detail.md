# Backlog 0008: Storefront phase 2b — product detail page

**Status:** Done (Owner duyệt 2026-12-22)  ·  **Priority:** High  ·  **Surfaces:** app  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere Storefront UI (phase 2b; design = ticket 0005)

## Context
Owner's requirements for the product detail page (2026-12-12). Route `/san-pham/[slug]`. **Auto-persisted:** No — Owner supplied the requirements.

## Requirements (Owner) — the page shows
- Product **image gallery**.
- Product **name**.
- Product **description**.
- Current **selling price**.
- **SKU** code.
- **Stock status**.
- **Product variants**, if any.
- **Quantity selector**.
- **Add to cart** button.
- **Related products** list.

## PM calls (Owner may override)
- **Gallery:** main image plus thumbnails; arrows on desktop, swipe on mobile; at least 3 placeholder images per product.
- **Price:** current price prominent; if on sale, show the original price struck through and a `-xx%` badge. VND via the shared formatter.
- **Variants:** model as options (e.g. màu sắc, dung lượng, kích cỡ) rendered as selectable chips. **Each variant has its own SKU, price/sale price, stock and (optionally) image**; choosing one updates price, SKU, stock status and gallery image. When a product has variants, "Thêm vào giỏ" requires a selection first (inline Vietnamese hint, no silent default); unavailable combinations are shown disabled.
- **SKU:** shown as "Mã SKU: …"; switches with the variant.
- **Stock status:** "Còn hàng", "Chỉ còn N sản phẩm" when low, "Hết hàng" (add-to-cart and quantity disabled).
- **Quantity:** stepper (− / input / +), min 1, max = min(stock, 10); never lets the user exceed stock; resets sensibly when the variant changes.
- **Add to cart:** writes to the client cart store (the same store behind the header badge from 0006; persisted in `localStorage`; line identity = product + variant). Shows a toast "Đã thêm vào giỏ hàng" with a "Xem giỏ hàng" action (points to a clean placeholder until phase 3). The header count updates immediately. Mobile: a sticky bottom bar with price and add-to-cart.
- **Description:** short highlights + full description, and a specifications table (the mock data has `specs`).
- **Related products:** same category (then same brand to fill), excluding the current one, 6–8 product cards from the shared card component.
- Breadcrumb (Trang chủ › Danh mục › Sản phẩm); unknown slug → proper Vietnamese not-found page.
- Not in the Owner's list, so **not built now**: customer reviews, Q&A, wishlist, share, recently viewed. Mention them in the report as candidates only.

## Plan
- app: design plan first (extend 0006 tokens), then build. Model additions (if 0006 lacks them): `sku`, `images[]`, `variants[]` (each: `sku`, `options`, `price`, `salePrice?`, `stock`, `imageIndex?`), `description`, `specs`. Adapter: `getProductBySlug(slug)`, `listRelatedProducts(slug, limit)`. These shapes are a **draft API contract**; flag any change. Tests for variant selection/price/stock logic, quantity limits, cart add (line identity, persistence).
- Out of scope: cart page, checkout, reviews, backend calls.

## Verification
`npm run lint`, `npm test` (counts), `npm run build`; dev smoke on a product with variants, one without, one on sale, one out of stock, and an unknown slug (404 page); screenshots desktop + ~500px; PM re-runs lint/test.

## Outcome
- Files changed: `frontend/src/` — real `/san-pham/[slug]` page (breadcrumb, gallery, buy box, description + specs table, related products), `features/catalog/detail/{offer.ts,ProductDetail,ProductGallery,VariantPicker,QuantityStepper}`, `components/Toast.tsx`, `app/san-pham/[slug]/not-found.tsx`, `listRelatedProducts` in the adapter, `ProductArt` index/sizes/priority, **`lib/stock.ts`** (`StockStatus`, `LOW_STOCK_THRESHOLD = 5`, `getStockStatus(available)`) and **`lib/labels/vi.ts`** (`STOCK_STATUS_LABEL`), used by detail, card, listing filter and chips; old `features/catalog/stock.ts` removed.
- Verified via (agent): tsc 0; lint clean; 85 tests / 12 files; `next build` 22 pages; dev smoke + CDP screenshots 1366/500/390 of variants (before/after), unavailable combos, sale, out of stock, add-to-cart toast + badge update + localStorage line `{productId, variantSku, quantity}`, sticky mobile bar, not-found page; console clean; no horizontal overflow. Swipe gestures not exercised.
- Verified via (PM, independent): `npm run lint` exit 0; `npm test` 12 files / 85 passed; `npm run build` exit 0; `lib/stock.ts` and `lib/labels/vi.ts` exist, old stock file gone. PM did not view screenshots or run the dev server.
- Contract (draft API): product model unchanged; new `listRelatedProducts(slug, limit = 8)` = same subcategory → same category → same brand → best sellers elsewhere (the 4th tier added by the agent because categories hold only 5 products); cart line = productId + optional variantSku; stepper max = min(stock, 10) and add is also capped by stock minus what the cart already holds (real API must enforce).
- Notes: unknown slug returns HTTP 200 with the not-found UI in dev (same streaming effect as 0007; production status code unchecked); "highlights" = first 3 specs after brand (a real highlights field would be a model addition); mock descriptions are one sentence so that card looks thin; low-stock text now "Sắp hết hàng (chỉ còn N sản phẩm)".
- Harness delta: Testing Library drops the leading space of an `sr-only` child, so a chip named "XL(Hết hàng)" also matches loose name queries — use `^name(\s*\(|$)`; the stock rule and labels now live only in `lib/stock.ts` and `lib/labels/vi.ts`.
