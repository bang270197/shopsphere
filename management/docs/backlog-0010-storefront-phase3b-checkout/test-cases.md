# Test cases — Storefront phase 3b: checkout and order placement

**Ticket:** [backlog/0010-storefront-phase3b-checkout.md](../../backlog/0010-storefront-phase3b-checkout.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
Checkout page `/thanh-toan`, address management inside checkout, order placement (COD and Mock Payment), money contract (system-computed prices, tamper-proofing, price snapshot), order confirmation page `/don-hang/[ma]`. Surface: `app` (frontend, mock adapter), browser (Playwright). Gateway screens and the ten state banners are in 0011.

## Use cases (IDs the use-case doc must follow)
- UC-1 Reach checkout (sign-in gate, empty-cart and unavailable-line guards)
- UC-2 Choose and manage delivery address
- UC-3 Review order, unit prices, totals and shipping fee (read-only)
- UC-4 Place a COD order
- UC-5 Place a Mock Payment order
- UC-6 Order rejected for lack of stock
- UC-7 Prices cannot be tampered with
- UC-8 Confirmation shows the immutable price snapshot

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 | Signed out, cart has items | 1. Open `/thanh-toan` | Redirected to `/dang-nhap?next=/thanh-toan`; after demo sign-in lands on `/thanh-toan` |
| TC-02 | P1 | UC-1 | Signed in, cart empty | 1. Open `/thanh-toan` | Redirected to `/gio-hang` |
| TC-03 | P1 | UC-1 | Signed in, cart holds a line that became unavailable (admin hid the product) | 1. Open `/thanh-toan` | Sent back to the cart; checkout not usable until the line is removed |
| TC-04 | P0 | UC-2, UC-3 | Signed in, cart has items | 1. Open `/thanh-toan` | Four sections shown (address, products, payment method, confirm); seeded demo user shows 2 saved addresses, default one preselected; sticky summary on desktop, collapsed bar at ~390px |
| TC-05 | P0 | UC-2 | As TC-04 | 1. Choose the other saved address | Selection changes; the "Giao đến …" summary line follows the chosen address (shipping fee depends only on subtotal) |
| TC-06 | P1 | UC-2 | As TC-04 | 1. Add address with valid data (phone `0912345678`, province → district → ward, street detail of at least 5 characters) 2. Save | Address added to the list and selectable; same address appears in `/tai-khoan/dia-chi` |
| TC-07 | P1 | UC-2 | As TC-04 | 1. Add address with phone `912345678`, then `091234567`, then `0912abc678` | Each rejected with an inline phone error; nothing saved |
| TC-08 | P1 | UC-2 | As TC-04 | 1. Edit an address 2. Set another as default 3. Delete a non-selected one | Each action works; exactly one default always exists |
| TC-09 | P1 | UC-2 | The selected address is deleted | 1. Delete the currently selected address | A new choice is forced; "Đặt hàng" disabled until an address is selected |
| TC-10 | P0 | UC-3 | Cart subtotal < 500.000₫ | 1. Open `/thanh-toan` | Shipping 30.000₫; total = subtotal + 30.000₫; all amounts integer VND with `₫` |
| TC-11 | P0 | UC-3 | Cart subtotal ≥ 500.000₫ | 1. Open `/thanh-toan` | Shipping shown as "Miễn phí" (0₫); total = subtotal |
| TC-12 | P0 | UC-3 | Cart has a product with sale price and a variant with its own price | 1. Open `/thanh-toan` | Unit price per line uses sale/variant price; line total = unit price × quantity; SKU/variant options shown |
| TC-13 | P0 | UC-3, UC-7 | As TC-04 | 1. Inspect page for any input that edits unit price, line total or order total | None exist; products section is read-only |
| TC-14 | P0 | UC-4 | Signed in, in-stock items, address chosen | 1. Select COD 2. Click "Đặt hàng" | Redirect to `/don-hang/SSyyyymmdd####`; brief "Đang kiểm tra tồn kho" then banner "Đặt hàng thành công" + "Bạn sẽ thanh toán khi nhận hàng" |
| TC-15 | P0 | UC-4 | After TC-14 | 1. Read order page | Order status "Đã xác nhận" and payment status "Chờ thanh toán" shown as two separate badges under own headings; order code format `SS` + yyyymmdd + 4 digits |
| TC-16 | P0 | UC-4 | After TC-14 | 1. Open `/gio-hang` | The ordered lines are gone from the cart (see bug 0001 for the rejected case) |
| TC-17 | P0 | UC-5 | Signed in, in-stock items | 1. Select online payment (mô phỏng) 2. "Đặt hàng" | Order created; page never shows "Đặt hàng thành công" while waiting; shows "Đang kiểm tra tồn kho" then "Đơn hàng đang chờ thanh toán" with hold time; order status "Chờ thanh toán" |
| TC-18 | P0 | UC-4, UC-8 | After TC-14 | 1. Note total on checkout 2. Compare with order page 3. Reload order page later | Lines, unit prices, shipping, total, recipient and phone equal what was confirmed; unchanged on reload |
| TC-19 | P0 | UC-8 | Order placed; admin changes a product price afterwards | 1. Reopen the order page | Order still shows the price at placement (snapshot), not the new price |
| TC-20 | P0 | UC-7 | Cart has lines | 1. In `localStorage` add `price: 1` (also `unitPrice`, `total`) to a cart line 2. Reload `/thanh-toan` and place a COD order | Quote and order total unchanged vs. untampered cart; tampered fields ignored |
| TC-21 | P1 | UC-7 | An order exists | 1. Edit the stored order's `total` in `shopsphere.mock-db` 2. Open the order page | Page refuses to show the tampered order (snapshot integrity error), no wrong total displayed |
| TC-22 | P0 | UC-6 | Checkout open, items in stock | 1. Click "Đặt hàng" 2. Within the 1.5 s "Đang kiểm tra tồn kho" window set `db.shipped[productId]` in `shopsphere.mock-db` so requested quantity exceeds available | Order ends "Bị từ chối do hết hàng"; banner "Không thể đặt hàng do không đủ tồn kho"; table lists each line with requested vs. available; payment shown as "Không phát sinh thanh toán" |
| TC-28 | P1 | UC-6 | Checkout open | 1. Set `db.shipped[productId]` (key is `productId` or `productId::sku`) so only part of the requested quantity is available (e.g. cart 2, available 1) 2. Click "Đặt hàng" | Stays on `/thanh-toan` with an inline out-of-stock notice (`OUT_OF_STOCK`); no order is stored. If available is 0 the cart guard (UC-1) redirects to `/gio-hang` with "Hết hàng" instead; still no order |
| TC-23 | P1 | UC-3 | Product price changes between opening checkout and placing | 1. Open checkout 2. Change the price in the mock db 3. Click "Đặt hàng" | UI asks the customer to review the new total and confirm again; no order placed at the old price |
| TC-24 | P1 | UC-4 | "Đặt hàng" clicked twice quickly / back-forward | 1. Double-click "Đặt hàng" | Only one order is created (idempotent) |
| TC-25 | P1 | UC-1..8 | Any checkout/order page | 1. Scan rendered text | No raw enum codes (`PENDING_PAYMENT`, `CONFIRMED`, `SUCCEEDED`…); all labels Vietnamese |
| TC-26 | P2 | UC-3 | Viewport 390px and 1366px | 1. Open `/thanh-toan` | No horizontal overflow; summary bar usable on mobile |
| TC-27 | P1 | UC-5 | Mock Payment order in TC-17 | 1. Check stock availability of the product in `/san-pham/...` | Available quantity reduced by the held amount; physical stock not reduced |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
- Demo user from `frontend/documents/ui-test-guide.md` section A (e.g. `minhanh@example.vn`, 2 seeded addresses). Mock data only; no real credentials.
- Stock shortage: set `db.shipped[productId]` in the `shopsphere.mock-db` localStorage key, as recorded in bug 0001 "Harness delta". To reach the rejected state (TC-22) inject it AFTER clicking "Đặt hàng", inside the 1.5 s inventory-check window (a shortage injected before the click only gives the inline notice, TC-28).
- Clock: use the simulation panel "Tua nhanh" (ticket 0011) for time-based cases.

## Out of scope
Simulated gateway screens and the ten banner states (0011), orders list (0013), detail (0014), tracking (0015), real backend, voucher codes, real payment gateways.
