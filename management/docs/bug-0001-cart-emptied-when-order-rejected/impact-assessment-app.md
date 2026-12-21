# Impact assessment — Cart is emptied even when the order is rejected for lack of stock (app)

**Ticket:** [bugs/0001-cart-emptied-when-order-rejected.md](../../bugs/0001-cart-emptied-when-order-rejected.md) · **Tier:** Light · **Date:** 2026-12-20
**Severity:** Medium · **Fix risk:** Low
**Test cases:** [test-cases.md](test-cases.md)

> Written from the final code in `projects/shopsphere/frontend`. Paths are under `src/`. The pre-fix line numbers no longer exist; the cause is taken from the ticket's Outcome and the replaced comment in the code.

## 1. The defect
- **Symptom:** after "Đặt hàng", the customer's cart was emptied. If the stock check then rejected the order (`REJECTED_OUT_OF_STOCK`), the banner "Không thể đặt hàng do không đủ tồn kho" offered "Quay lại giỏ hàng", which landed on an empty cart. The customer had to rebuild the basket by hand, with no way to correct the quantities.
- **Root cause:** checkout removed the ordered lines from the cart at the moment `placeOrder` succeeded (`CheckoutPage` called `clearCart()` right after the call). But `placeOrder` only stores the order in `PENDING_INVENTORY`; whether the order is really accepted is decided about 1.5 s later by the asynchronous inventory check (`INVENTORY_CHECK_LATENCY_MS`, `lib/api/orderEngine.ts`). The cart was therefore consumed on a provisional result. The place where that call used to be is now `features/checkout/CheckoutPage.tsx:113` ("The cart is kept: the ordered lines leave it only once the inventory check accepts the order").
- **Trigger conditions:** happens when the check ends in `REJECTED_OUT_OF_STOCK`, which requires stock to fall short *after* placement (a shortage already visible at "Đặt hàng" is caught earlier as `OUT_OF_STOCK`, no order is stored and the cart was never cleared). It did not happen for accepted COD or Mock Payment orders, where emptying the cart was the wanted outcome.
- **Why tests didn't catch it:** the 0010 test asserted "the cart is emptied on success" at placement time and had no case for an order that is rejected afterwards, so it encoded the wrong timing. → **tests added:** `features/order/cartClearing.test.tsx:43` (rejected order leaves the cart intact) and the cases below; `features/checkout/CheckoutPage.test.tsx:118` was updated to "keeps the cart until the stock check accepts it".

```mermaid
sequenceDiagram
  actor U as Customer
  participant C as Checkout page
  participant A as Adapter
  participant O as Order page
  U->>C: Đặt hàng
  C->>A: placeOrder
  A-->>C: Order PENDING_INVENTORY
  Note over C: ✗ BEFORE: clearCart() right here
  C->>O: /don-hang/code
  Note over A: 1.5 s later: shortage found
  A-->>O: REJECTED_OUT_OF_STOCK
  O-->>U: Quay lại giỏ hàng -> empty cart
  Note over C,O: ✓ AFTER: cart untouched at placement
  Note over O,A: order page sees an accepted status -> claimCartClear(code)
  A-->>O: lines (first time only), flag cartCleared stored with the order
  O->>O: removeOrderedLines(lines)
  Note over O: REJECTED / EXPIRED / CANCELLED never claim: cart intact
```

## 2. Impact of the bug (before the fix)
- **Who/what was affected:** a customer whose order was rejected for stock in the 1.5 s window; app only (storefront checkout and order page).
- **Data impact:** none on orders, stock or prices. The loss was the customer's cart contents in `localStorage` (lines and quantities), recoverable by re-adding products.
- **Duration & scale:** from 0010 (opened 2026-12-12) until the fix; reported by the app agent in the 0011 report and confirmed by the PM on 2026-12-13. The mock environment has no real customers; formal QA could not reach the rejected path through the UI (smoke report `qa-smoke-frontend-2026-12-18`, row "SF-77 + bug 0001 rejected-order path": BLOCKED, needs a test hook).
- **Workaround that existed:** go back and add the products again.

## 3. Impact of the fix (what it changes)
- **Files / modules changed:**
  - `features/checkout/CheckoutPage.tsx:113` — no `clearCart()` at placement.
  - `lib/models/order.ts:197` — optional `Order.cartCleared`, outside the snapshot seal (mutable, so setting it does not break `SNAPSHOT_TAMPERED` checks).
  - `lib/api/orderEngine.ts:63` (`CART_CLEARING_STATUSES` = `PENDING_PAYMENT`, `CONFIRMED`, `PROCESSING`, `SHIPPED`, `COMPLETED`) and `:289` (`claimCartClear`).
  - `lib/api/orders.ts:69` and `lib/api/index.ts` — adapter function `claimCartClear(code)` (ownership and seal checked).
  - `features/cart/cartStore.ts:177` — `removeOrderedLines(ordered)`: subtracts the ordered quantity per line, drops lines that reach zero, keeps extra units.
  - `features/order/useOrder.ts:47-57` — once the order is in an accepting status and `cartCleared` is unset, claims and removes the lines; failures of the claim are swallowed.
- **Behavior visible to consumers:** the cart now empties when the order page first sees the order accepted (about 1.5 s after "Đặt hàng"), not at the click. For `REJECTED_OUT_OF_STOCK`, `EXPIRED` and `CANCELLED` orders that were never accepted the cart is left as it was. Reloading, opening the order in a second tab, or visiting it later never removes lines again, and never removes units the customer added back afterwards. The old `clearCart()` helper remains in `cartStore.ts:189` but checkout no longer calls it.
- **Contract touched?** Additive only: a new optional field `Order.cartCleared` and a new adapter function `claimCartClear`. No existing field or behaviour of the 0010 contract changed (see [api-design-app.md](../backlog-0010-storefront-phase3b-checkout/api-design-app.md)); no BREAKING change. A real backend would need an equivalent "cart consumed" notion (or clear the server-side cart on acceptance).
- **Other surfaces affected:** none (no api or ops involvement). The gateway page also reads orders through `useOrder`, so it can perform the claim as well; the result is the same.
- **Data / migration impact:** none for new orders. Seeded demo orders are marked `cartCleared: true` (except checking, rejected and expired ones, which never clear) so opening them never touches the cart (`lib/api/demoOrders.ts:139`). Orders already stored in a browser before this fix have no flag (see risk below).

## 4. Regression risk
```mermaid
flowchart LR
  F["claimCartClear + removeOrderedLines"] --> A[Checkout: place COD / Mock order]
  F --> B[Order page and gateway page via useOrder]
  F --> C[Demo orders in the order list]
  B --> D[Cart count in header, /gio-hang]
  F --> E[Second checkout after the first order]
```
- **Areas that could break:** the checkout-to-order handoff; any page that uses `useOrder` (order page, gateway); the cart badge and `/gio-hang` after an order; multi-tab behaviour (two tabs claim through the same stored flag in `transact`, so one wins).
- **Tests covering them:** `features/order/cartClearing.test.tsx` (10 tests): rejected order leaves the cart (`:43`); an order still being checked does not touch it (`:58`); accepted COD clears exactly the ordered lines once (`:65`); accepted Mock Payment clears too (`:78`); reload, second tab or later visit never removes re-added lines (`:86`); two tabs at once remove once (`:110`); units added back to the same line are kept (`:119`); expired and cancelled orders never consume the cart (`:128`); a second order's checkout is unaffected (`:142`); plus `removeOrderedLines` unit tests (`:160`, `:174`). `features/checkout/CheckoutPage.test.tsx:118`. Recorded runs: `npm run lint` exit 0; `npm test` 33 files / 445 passed; `npm run build` exit 0; headless Chrome: rejected order left the cart `[p010x2, p004x1]` intact and `/gio-hang` showed both lines; accepted COD cleared once (`cartCleared=true`) and a re-added line survived reload and a second tab.
- **Not covered / known limits (accepted in the ticket, no action):**
  - The clear happens when the order page sees the accepted status; closing the tab within about 1.5 s of placing leaves the lines in the cart.
  - During the ~1.5 s check the cart still shows the ordered lines, so a duplicate order is possible if the customer goes back to checkout in that window. Candidate guard, outside this bug.
  - A tiny window between the stored claim and `removeOrderedLines` in the browser (tab closed in between) would set the flag without removing the lines. Not tested.
  - An order stored in a browser before this fix and already in an accepting status has no `cartCleared` flag; opening it would claim once and subtract its quantities from whatever the cart then holds. Mock-only (local storage that predates the fix; "Clear site data" removes it); not covered by a test and worth knowing when QA reuses an old browser profile.
  - Formal black-box QA could not reach the rejection through the UI in the earlier smoke run; the end-to-end cases rely on injecting the shortage during the inventory-check window (see the test-case note in the final report).

## 5. Rollout & rollback
- **Deploy notes:** frontend-only; no flag, no migration, no ordering constraint. Ships with the storefront build.
- **Rollback:** revert the six files above and the new test file; restore `clearCart()` at placement. Safe at any time: `Order.cartCleared` is optional and simply ignored by the old code, and orders already stored remain valid.
- **Post-fix checks:** (1) place a COD order and confirm `/gio-hang` is empty after "Đặt hàng thành công"; (2) place a Mock Payment order and confirm the cart is empty while "Đang chờ thanh toán"; (3) force a shortage during the check and confirm the cart is intact and "Quay lại giỏ hàng" shows both lines; (4) reload the order page, open it in a second tab and add a different product to the cart: the product stays.

## 6. Follow-ups
- Guard against a duplicate order during the ~1.5 s inventory check (candidate ticket; the cart still shows the lines).
- Decide how a real backend models the cart consumption (server-side cart cleared on acceptance) before the `order` module is built.
- Candidate: a deterministic way for QA to make the check reject (a test hook or a fixture) so the rejected path is black-box testable.
- Candidate: drop the now unused `clearCart()` helper or keep it for the account-level "empty cart" use, decided with the cart owner.
