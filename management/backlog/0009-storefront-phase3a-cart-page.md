# Backlog 0009: Storefront phase 3a — cart page

**Status:** Done (Owner duyệt 2026-12-22)  ·  **Priority:** High  ·  **Surfaces:** app  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere Storefront UI (phase 3 "buying", part a; checkout = 3b, orders = 3c, requirements not yet given)

## Context
Owner's requirements for the cart (2026-12-12). Route `/gio-hang`. Extends the client cart store from 0006/0008 (`localStorage`, lines keyed by product + variant). **Auto-persisted:** No — Owner supplied the requirements.

## Requirements (Owner)
- Show the list of selected products.
- Change a product's quantity.
- Remove a product from the cart.
- Show unit price (đơn giá) and line total (thành tiền).
- Show the provisional subtotal (tổng tiền tạm tính).
- Continue shopping.
- Go to the checkout page.
- Show an empty-cart state.

## PM calls (Owner may override)
- **Line display:** image, name (links to the product page), selected variant options (e.g. "Màu: Đen · 256GB"), SKU in small text, unit price (sale price with the original struck through), quantity stepper, line total, remove button.
- **Prices come from the catalog at render time**, not from the stored line (the store keeps only product, variant, quantity), so a price change in the catalog is reflected. Money = integer VND via the shared formatter.
- **Quantity:** min 1, max = min(stock of that product/variant, 99); typing is clamped; reaching the stock limit shows "Chỉ còn N sản phẩm". Removal is only via the remove button (quantity never goes to 0), with a toast "Đã xóa … khỏi giỏ hàng" and an **Hoàn tác** (undo) action.
- **Stock wording** comes from the shared `StockStatus` helper introduced by 0010's rules (`IN_STOCK` Còn hàng / `LOW_STOCK` Sắp hết hàng / `OUT_OF_STOCK` Hết hàng); use the existing `getStockStatus` in `src/lib/stock.ts` and the label map `src/lib/labels/vi.ts` (built in 0008) — no inline stock strings. Quantity limits use *available* stock.
- **Unavailable lines** (product/variant now out of stock or no longer in the catalog): shown muted with a clear message, excluded from the subtotal, and they block the checkout button until removed or fixed.
- **Summary panel:** "Tạm tính (N sản phẩm)" and the subtotal; a note that shipping fee and any discount are calculated at checkout (no shipping or voucher logic here — not requested). Desktop: sticky right column. Mobile: a sticky bottom bar with the subtotal and the checkout button.
- **Buttons:** "Tiếp tục mua sắm" → `/` (or the last listing page if known); "Tiến hành thanh toán" → `/thanh-toan` (a placeholder page until 3b); disabled when the cart is empty or has blocking lines.
- **Empty state:** illustration/icon, "Giỏ hàng của bạn đang trống", and a primary "Tiếp tục mua sắm" button, plus a few suggested products (reuse best sellers).
- **Header badge** = total quantity of valid lines; updates live, also across browser tabs (listen to the `storage` event).
- Skeleton on first paint (the store is read client-side), no hydration mismatch.
- Not built now (not requested): vouchers, select-some-items checkboxes, save-for-later, shipping estimate. Mention them in the report as candidates.

## Plan
- app: design plan first (extend existing tokens), then build. Extend the cart store with `setQuantity`, `removeLine`, `restoreLine` (undo), `clear`, and pure selectors for totals; keep `addToCart` behavior. Add tests: totals (sale vs regular price, VND integers), quantity clamping, removal and undo, unavailable-line handling, persistence and cross-tab sync, empty state render.
- Out of scope: checkout, orders, auth, backend calls.

## Verification
`npm run lint`, `npm test` (counts), `npm run build`; dev smoke; screenshots at desktop and ~390–500px for a cart with several lines (including one on sale, one with variant, one unavailable) and for the empty state; PM re-runs lint/test.

## Outcome
- Files changed: `frontend/src/features/cart/*` (`cartLines.ts`, `useCart.ts`, `CartPage`, `CartLineRow`, `CartSummaryPanel`, `CartEmpty`, `CartSkeleton`, `lastListing.ts`, `RememberListing`, tests), real `/gio-hang` page, `cartStore.ts` additions, `Toast` button action, `TrashIcon`, `QuantityStepper` props, `getProductsByIds` in the adapter, `stockLimitMessage` in `lib/labels/vi.ts`.
- Verified via (agent): tsc 0; lint clean; 123 tests / 15 files; `next build` 22 pages; dev smoke 200 on `/gio-hang`, `/thanh-toan`; CDP screenshots at 1366/500/390px of a 5-line cart (sale, variant, stock-limit, regular, out-of-stock), undo toast, stock limit, empty state; subtotal 20.556.000₫ matched by hand; no overflow; console clean.
- Verified via (PM, independent): `npm run lint` exit 0; `npm test` 15 files / 123 passed; `npm run build` exit 0; no dev server left on :3000 (the remaining `node` processes are MCP servers). PM did not view screenshots.
- Contract (draft) — cart store additions: `setQuantity` (1..99, never 0), `removeLine` → `{line, index}`, `restoreLine`, `clearCart`, `parseCart`, `getCartSnapshot`; line shape unchanged (productId, optional variantSku, quantity). Adapter: `getProductsByIds(ids)`. **Stock seam:** `availableUnits(product, variant)` in `cartLines.ts` is the only place the cart reads stock — 0010 must switch it to the reservation-aware *available*.
- Behaviours: stock drop below stored quantity → quantity reduced with message and saved; unavailable (out of stock / product or variant gone / variant line without variant SKU) excluded from subtotal and badge and blocks checkout; one undo slot; "Tiếp tục mua sắm" returns to the last listing (same-site path from `sessionStorage`).
- Harness delta: skeleton-first tests need `renderToString` (jsdom renders the client snapshot at once); in Bash a stray `cat > file` heredoc hangs the shell; read screenshots one at a time.
