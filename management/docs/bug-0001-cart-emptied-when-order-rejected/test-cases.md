# Test cases — Bug 0001: cart emptied even when the order is rejected for lack of stock

**Ticket:** [bugs/0001-cart-emptied-when-order-rejected.md](../../bugs/0001-cart-emptied-when-order-rejected.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
Cart clearing after order placement. The ordered lines leave the cart only once the inventory check accepted the order; a rejected order leaves the cart intact; clearing happens once. Surface: `app`, dev server, mock adapter.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | Regression | Cart holds products A×2 and B×1, checkout open, all in stock | 1. Click "Đặt hàng" (COD) 2. Within the 1.5 s inventory-check window set `db.shipped[A]` in `shopsphere.mock-db` so A is short 3. Wait for the check to end 4. Click "Quay lại giỏ hàng" | Order "Bị từ chối do hết hàng"; `/gio-hang` still shows A×2 and B×1; cart in `localStorage` unchanged |
| TC-02 | P0 | Fix | Cart A×1, in stock | 1. Place a COD order 2. Wait for "Đặt hàng thành công" 3. Open `/gio-hang` | Ordered lines gone; cart empty |
| TC-03 | P0 | Fix | Cart A×1, in stock | 1. Place a Mock Payment order 2. Wait for "Đang chờ thanh toán" 3. Open `/gio-hang` | Ordered lines gone (order is active) |
| TC-04 | P0 | Idempotent | After TC-02, add product C to the cart | 1. Reload the order page 2. Open the same order in a second tab 3. Open `/gio-hang` | C still in the cart; nothing removed twice |
| TC-05 | P1 | Extra units | Cart A×3, order only reaches checkout lines A×3, then customer re-adds A×1 after the order | 1. Reload order page 2. Open `/gio-hang` | A×1 (the re-added unit) remains |
| TC-06 | P1 | Other states | Mock Payment order that expires or is cancelled by the customer before the cart was used again | 1. Open `/gio-hang` after the cancel/expiry | Cart matches the rule: lines were removed only if the order had been accepted before; a never-accepted order did not consume the cart |
| TC-07 | P1 | Isolation | After TC-02 | 1. Add items and place a second order | Second order works; its lines cleared once; first order unaffected |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Demo user from `frontend/documents/ui-test-guide.md`. Stock shortage: open `shopsphere.mock-db` in browser devtools `localStorage`, set `db.shipped[productId]` to a number that leaves less than the requested quantity available, *after* clicking "Đặt hàng", inside the 1.5 s `PENDING_INVENTORY` window (a shortage injected before the click only gives an inline `OUT_OF_STOCK` notice on checkout and no order). Do it with a script (e.g. Playwright `page.evaluate`) timed right after the click. Old browser profiles holding orders from before the fix lack the `cartCleared` flag: use a fresh profile.

## Out of scope
Guard against duplicate orders during the ~1.5 s inventory check (accepted limit, ticket 0011/bug outcome); closing the tab inside that window.
