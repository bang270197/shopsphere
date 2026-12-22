# Bug 0001: Cart is emptied even when the order is rejected for lack of stock

**Status:** Done (Owner duyệt 2026-12-22)
**Priority:** Medium
**Surfaces:** app
**Doc tier:** Light
**Opened:** 2026-12-13
**Reported by:** app agent (ticket 0011 report, note 3); confirmed by PM

## Context
0010 removes the ordered lines from the cart **at placement**. The inventory check is asynchronous (`PENDING_INVENTORY`), so when it ends in `REJECTED_OUT_OF_STOCK` the customer has already lost the cart; the "Quay lại giỏ hàng" link on the rejection screen lands on an empty cart. The Owner's rule is that a rejected order must explain why it could not be placed, and the customer should be able to correct the cart (no "Điều chỉnh theo tồn kho" button — not in the Owner's action list). 0010 specified: "on success the ordered cart lines are removed".
**Auto-persisted:** Yes — rubric (1 surface / correction / no call / internal).

## Plan
- app (`frontend/`): remove the ordered lines from the cart **only once the order has been accepted by the inventory check** (status left `PENDING_INVENTORY` for `PENDING_PAYMENT` or `CONFIRMED`), not at placement. For `REJECTED_OUT_OF_STOCK`, `EXPIRED` and `CANCELLED` the cart is left as it was (an order that never became active must not consume the cart). The removal must be idempotent (reloading the order page, opening it in two tabs, or revisiting it later never removes lines twice or removes lines the customer re-added afterwards — key it on a per-order "cart cleared" flag stored with the order or the mock db, not on the page's lifecycle).
- Add tests: rejected order leaves the cart intact; accepted COD and accepted Mock-pending orders clear exactly the ordered lines once; reload/second tab/re-added lines are not affected; checkout of a second order is unaffected.
- Out of scope: any new button or flow; engine rules; other screens.

## Outcome
<!-- filled post-execution -->
- Files changed (`frontend/src`): `features/checkout/CheckoutPage.tsx` (no `clearCart()` at placement); `lib/models/order.ts` (optional `Order.cartCleared`, outside the seal); `lib/api/orderEngine.ts` (`CART_CLEARING_STATUSES` = PENDING_PAYMENT, CONFIRMED, PROCESSING, SHIPPED, COMPLETED; `claimCartClear`); `lib/api/{orders,index}.ts` (adapter `claimCartClear(code)`, ownership + seal checked); `features/cart/cartStore.ts` (`removeOrderedLines`: subtracts ordered quantities, keeps extra units); `features/order/useOrder.ts` (claims and clears once accepted); tests `CheckoutPage.test.tsx` updated, new `features/order/cartClearing.test.tsx` (10 tests).
- Verified via (agent): tsc clean; eslint clean; 445 tests; build green; headless Chrome: rejected order leaves cart `[p010x2, p004x1]` intact and `/gio-hang` shows both lines; accepted COD clears once (`cartCleared=true`), re-added line survives reload and a second tab.
- Verified via (PM, independent): `npm run lint` exit 0; `npm test` 33 files / 445 passed; `npm run build` exit 0; no dev server left.
- Known limits (accepted, no action): the clear happens when the order page sees the accepted status (checkout always lands there; closing the tab within ~1.5 s leaves lines in the cart); during the ~1.5 s inventory check the cart still shows the ordered lines, so a duplicate order is possible if the customer goes back to checkout in that window — candidate guard, outside this bug.
- Harness delta: playwright-core can drive the installed Chrome (`executablePath` set) without a project dependency; simulate a stock rejection by setting `db.shipped[productId]` in the `shopsphere.mock-db` localStorage key.
- Docs and QA (2026-12-20): [docs/bug-0001-cart-emptied-when-order-rejected](../docs/bug-0001-cart-emptied-when-order-rejected/) — test-cases (PM/BA), use-case/API design or impact assessment (app), qa-report **PASS**.
