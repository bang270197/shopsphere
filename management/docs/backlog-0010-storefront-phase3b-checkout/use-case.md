# Use cases — Storefront phase 3b: checkout and order placement

**Ticket:** [backlog/0010-storefront-phase3b-checkout.md](../../backlog/0010-storefront-phase3b-checkout.md) · **Surfaces:** app · **Tier:** Full · **Date:** 2026-12-20
**Test cases:** [test-cases.md](test-cases.md) · **API design:** [api-design-app.md](api-design-app.md)

> Written from the code as it stands today (`projects/shopsphere/frontend`). Tickets after 0010 reshaped some surfaces the order page sits on (0011 state banners and gateway, 0013 order list, 0014 detail layout, 0015 tracking, phase 4 real sign-in). Where that matters it is said in place.

## Summary
A signed-in customer reviews the cart on one page (`/thanh-toan`), picks or manages a saved delivery address, sees the system-computed unit prices, shipping fee and total, chooses COD or the simulated online payment, and places the order. The order is stored with an immutable, sealed price snapshot in the mock adapter and opened on `/don-hang/[ma]`. The ticket also fixes the money contract the future `order` / `payment` / `inventory` backend modules must honour: the client sends identifiers and intent only, never a price.

## Actors
- **Customer (signed in):** builds the cart, checks out, places and views the order.
- **Visitor (signed out):** is sent to sign in first.
- **Mock adapter (stands in for the backend):** prices, validates stock, stores the order, runs the inventory check and the hold clock.
- **Staff (simulated):** moves an order through fulfilment (`advanceOrder`, `markCodPaid`, `refundOrder`); the UI that drives it is the admin area and the dev-only simulation panel (0011).

## Use cases

### UC-1 — Reach checkout (sign-in gate, empty-cart and unavailable-line guards)
- **Actor:** Customer or Visitor · **Preconditions:** none · **Trigger:** opens `/thanh-toan` (usually from "Tiến hành thanh toán" in the cart).
- **Main flow:** 1. Browser storage is read (until then a skeleton is shown). 2. `checkoutRedirect` decides: stay or redirect. 3. A signed-in customer with a buyable, non-empty cart stays; the page asks the adapter for a quote.
- **Alternative / error flows:**
  - Signed out → redirected to `/dang-nhap?next=/thanh-toan`; after sign-in the customer returns to checkout (`safeNext` only accepts same-site paths).
  - Cart empty → redirected to `/gio-hang`.
  - Cart holds a line that can no longer be bought (hidden product, out of stock; cart summary `canCheckout = false`) → redirected to `/gio-hang`.
  - Right after a successful placement the guard is switched off (`placed`), so the page does not bounce to the cart while navigating to the order.
- **Postconditions:** the checkout page is shown, or the visitor is on sign-in / cart.
- **Business rules:** checkout needs a signed-in user because the Owner asked for *saved* addresses (PM call 0010). Guard logic: `src/features/checkout/guards.ts`.

```mermaid
flowchart TD
  A[Open /thanh-toan] --> B{Storage read?}
  B -- no --> S[Skeleton]
  S --> B
  B -- yes --> C{Signed in?}
  C -- no --> D["/dang-nhap?next=/thanh-toan"]
  C -- yes --> E{Cart has lines<br/>and all buyable?}
  E -- no --> F["/gio-hang"]
  E -- yes --> G[quoteOrder with identifiers + quantities]
  G --> H[Checkout page: 4 sections + summary]
```

### UC-2 — Choose and manage delivery address
- **Actor:** Customer · **Preconditions:** signed in, on checkout · **Trigger:** section 1 "Địa chỉ giao hàng".
- **Main flow:** 1. The saved addresses are listed as cards with a radio, the default badge and edit/delete. 2. The default address is preselected (`choice = "default"`). 3. The customer selects another card, or opens the dialog to add/edit. 4. The dialog has: họ tên, số điện thoại, tỉnh/thành phố → quận/huyện → phường/xã (cascading selects from a small static dataset), địa chỉ cụ thể, nhãn, "đặt làm mặc định". 5. Save writes through the shared address book (`createAddress`/`updateAddress`), so the same list appears in `/tai-khoan/dia-chi`.
- **Alternative / error flows:**
  - Invalid field → inline message per field, nothing saved (`validateAddressInput`, same function in the dialog and the adapter): recipient 2–60 chars; phone must match `/^0\d{9}$/`; province/district/ward must be a valid chain; street 5–120 chars; label must be "Nhà riêng" or "Văn phòng".
  - Delete the selected address → the selection becomes "none"; "Đặt hàng" is disabled with "Chọn địa chỉ giao hàng để đặt hàng." until another is chosen.
  - Delete the default → the oldest remaining address becomes default (adapter keeps exactly one default whenever any address exists). A default cannot be un-defaulted directly; make another the default.
  - Escape closes the dialog and focus returns to the button that opened it.
- **Postconditions:** address book updated; chosen address id is what `placeOrder` receives.
- **Business rules:** the seeded demo user has 2 addresses. The shipping fee does not depend on the address (it depends on the subtotal only); the address is snapshotted into the order at placement.

```mermaid
flowchart TD
  A[Section 1] --> B{Action}
  B -- choose card --> C[selected = card]
  B -- add / edit --> D[Dialog]
  D --> E{validateAddressInput ok?}
  E -- no --> F[Inline errors, nothing saved] --> D
  E -- yes --> G[createAddress / updateAddress] --> C
  B -- delete --> H{Was it selected?}
  H -- yes --> I[selected = none, Đặt hàng disabled]
  H -- no --> J[List refreshed]
  B -- set default --> K[setDefaultAddress]
```

### UC-3 — Review order, unit prices, totals and shipping fee (read-only)
- **Actor:** Customer · **Preconditions:** UC-1 passed · **Trigger:** sections 2 "Sản phẩm trong đơn" and the sticky summary (mobile: a bottom bar).
- **Main flow:** 1. The page sends `quoteOrder({ lines })` where each line is `{ productId, variantSku?, quantity }` built from the cart (lines flagged with an issue are left out). 2. The adapter prices every line from the catalog: variant price if a variant, else product price; the sale price when lower than list. 3. The page shows per line: name, options, SKU, unit price, quantity, line total; then subtotal, shipping fee, discount (always 0) and total.
- **Alternative / error flows:**
  - Quote fails with `OUT_OF_STOCK` → a notice names each line "bạn chọn N, hiện chỉ còn M" and links back to the cart.
  - Any other quote failure → generic notice, "quay lại giỏ hàng và thử lại".
  - While the quote is pending, "Đặt hàng" is disabled with "Đang tính giá đơn hàng…".
- **Postconditions:** the quote (with `quoteToken`) is held in component state for UC-4/5.
- **Business rules:** shipping 30.000₫, free when subtotal ≥ 500.000₫. Money is integer VND, formatted by the shared `formatVnd`. There is no input that edits a unit price, line total or order total anywhere on the page. Prices come only from the adapter.

```mermaid
flowchart LR
  C[Cart lines<br/>productId, variantSku, quantity] --> Q[quoteOrder]
  Q --> P[Price from catalog<br/>sale price if lower]
  P --> T["subtotal + shipping (30.000 or 0) - discount 0 = total"]
  T --> V[Read-only view + quoteToken]
```

### UC-4 — Place a COD order
- **Actor:** Customer · **Preconditions:** address selected, quote loaded, payment method "Thanh toán khi nhận hàng (COD)" (default) · **Trigger:** "Đặt hàng" (desktop section 4, or the mobile bar).
- **Main flow:** 1. `placeOrder({ lines, addressId, paymentMethod: "COD", quoteToken, idempotencyKey })`. 2. The adapter re-prices from the catalog, re-validates stock, compares the token, stores the order in `PENDING_INVENTORY` (payment `PENDING`) and returns it. 3. The page navigates to `/don-hang/<code>`. 4. The order page shows "Đang kiểm tra tồn kho", re-reading every 0.4 s. 5. After the simulated 1.5 s check, a COD order becomes `CONFIRMED` with a non-expiring reservation; the page shows "Đặt hàng thành công — Bạn sẽ thanh toán khi nhận hàng". 6. Once accepted, the ordered lines leave the cart (see bug 0001).
- **Alternative / error flows:**
  - `PRICE_CHANGED` → the new total is shown with "Giá đã thay đổi"; the button turns into "Xác nhận giá mới và đặt hàng"; nothing was stored at the old price.
  - `OUT_OF_STOCK` at placement → notice listing the lines; no order is stored.
  - `INVALID_ADDRESS` → "Địa chỉ giao hàng không còn hợp lệ", selection reset.
  - `UNAUTHENTICATED` → "Phiên đăng nhập đã hết. Vui lòng đăng nhập lại."
  - Double click / back-forward → the same `idempotencyKey` returns the first order; the button also disables while `placing`.
- **Postconditions:** one order `SS` + `yyyymmdd` + 4 digits (Vietnam date, one sequence per day), `CONFIRMED`, payment `PENDING`, reservation `HELD`.
- **Business rules:** "Đặt hàng thành công" is shown only for `CONFIRMED` or later, never during `PENDING_INVENTORY`. Order status and payment status are two separate badges under their own headings ("Trạng thái đơn hàng" / "Trạng thái thanh toán"); a COD order is `CONFIRMED` while payment stays "Chờ thanh toán" until staff record the cash.

```mermaid
flowchart TD
  A[Đặt hàng] --> B[placeOrder]
  B -->|PRICE_CHANGED| C[Show new total, ask to confirm again] --> A
  B -->|OUT_OF_STOCK| D[Notice with lines, no order]
  B -->|ok| E[/don-hang/code: Đang kiểm tra tồn kho/]
  E -->|check ok, COD| F[CONFIRMED: Đặt hàng thành công]
  E -->|check short| G[REJECTED: see UC-6]
```

### UC-5 — Place a Mock Payment order
- **Actor:** Customer · **Preconditions:** as UC-4 · **Trigger:** selects "Thanh toán trực tuyến mô phỏng (Mock Payment)" then "Đặt hàng".
- **Main flow:** 1. As UC-4 steps 1–4 with `paymentMethod: "MOCK_PAYMENT"`. 2. After the check the order becomes `PENDING_PAYMENT`; the reservation is `HELD` with `expiresAt = placedAt + 15 min` (fixed, never extended). 3. The order page says "Đơn hàng đang chờ thanh toán", shows the hold time and a mm:ss countdown, and offers "Thanh toán ngay" and "Hủy đơn hàng". 4. The payment itself (gateway, failure, retry, expiry) is ticket 0011.
- **Alternative / error flows:** as UC-4; plus a shortage found by the check → UC-6.
- **Postconditions:** order `PENDING_PAYMENT`, payment `PENDING`, stock held but `onHand` untouched.
- **Business rules:** the page never says "Đặt hàng thành công" while waiting. The held quantity lowers the *available* quantity shown in cards, detail and cart; physical stock is reduced only when the order reaches `SHIPPED`.

### UC-6 — Order rejected for lack of stock
- **Actor:** Mock adapter (system) · **Preconditions:** order in `PENDING_INVENTORY` · **Trigger:** the inventory check finishes (1.5 s after placement) and some line's requested quantity exceeds `available = onHand − active reservations`.
- **Main flow:** 1. The order moves to `REJECTED_OUT_OF_STOCK`, reservation `NONE`, `shortages` stores `{ productId, variantSku?, name, requested, available }` per offending line. 2. The order page shows "Không thể đặt hàng do không đủ tồn kho" with a table of requested vs available per line, payment shown as "Không phát sinh thanh toán", and the way back to the cart.
- **Alternative / error flows:** a shortage that already exists when "Đặt hàng" is pressed is caught earlier, at `placeOrder`, as `OUT_OF_STOCK` (UC-4 alternative flow) and no order is stored; `REJECTED_OUT_OF_STOCK` is reached only when stock disappears between placement and the end of the check.
- **Postconditions:** terminal order; nothing held; the cart is left intact (bug 0001).
- **Business rules:** always a per-line reason, never a generic error.

```mermaid
flowchart TD
  A[PENDING_INVENTORY] --> B{All lines available<br/>at check time?}
  B -- no --> C[REJECTED_OUT_OF_STOCK<br/>shortages per line, nothing held]
  B -- yes, COD --> D[CONFIRMED, hold without expiry]
  B -- yes, Mock --> E[PENDING_PAYMENT, hold 15 min]
```

### UC-7 — Prices cannot be tampered with
- **Actor:** Customer or anyone with browser devtools · **Preconditions:** a cart or an order exists in `localStorage` · **Trigger:** edits `localStorage`.
- **Main flow:** 1. A cart line gets extra fields such as `price`, `unitPrice`, `total`. 2. The checkout builds `OrderLineInput` from `productId`, `variantSku`, `quantity` only; in the adapter `pickLine` drops everything else. 3. Quote and order total are identical to the untampered cart.
- **Alternative / error flows:** editing a stored order's `total` (or any sealed field: code, user, placedAt, lines, subtotal, shippingFee, discount, total, currency, shippingAddress) breaks the seal; `getOrder` throws `SNAPSHOT_TAMPERED` and the order page shows "Không thể tải đơn hàng" instead of a wrong amount.
- **Postconditions:** no price the client supplied is ever used.
- **Business rules:** the seal is a checksum, not a cryptographic guarantee (mock only); a real backend stores the snapshot server-side.

### UC-8 — Confirmation shows the immutable price snapshot
- **Actor:** Customer · **Preconditions:** an order exists · **Trigger:** opens `/don-hang/<code>` (right after placing, or later).
- **Main flow:** 1. `getOrder(code)` returns the stored order (due transitions applied first). 2. The page renders from it only: code, placed-at time, delivery address snapshot, payment method and status, lines (SKU, options, unit price at placement, quantity, line total), subtotal, shipping, total.
- **Alternative / error flows:** unknown code or another user's order → "Không tìm thấy đơn hàng"; signed out → sign-in with `next` back to the order.
- **Postconditions:** none (read only).
- **Business rules:** never a fresh calculation. A later catalog price change, an address edit or an address delete does not change the order. Customer text is Vietnamese; no raw enum code (`PENDING_PAYMENT`, `SUCCEEDED`, …) is rendered. The 0010 buttons "Tiếp tục mua sắm" and "Xem đơn hàng của tôi" are now covered by "Quay lại danh sách đơn hàng" on the 0014 order page (0014 removed "Tiếp tục mua sắm" from the page).

## Lifecycle
Order status (staff and system transitions are the adapter's `ORDER_TRANSITIONS`; customers cancel only from `PENDING_PAYMENT` and `CONFIRMED`):

```mermaid
stateDiagram-v2
  [*] --> PENDING_INVENTORY: placeOrder
  PENDING_INVENTORY --> PENDING_PAYMENT: check ok, Mock Payment
  PENDING_INVENTORY --> CONFIRMED: check ok, COD
  PENDING_INVENTORY --> REJECTED_OUT_OF_STOCK: shortage
  PENDING_PAYMENT --> CONFIRMED: payment succeeded / switchToCod
  PENDING_PAYMENT --> EXPIRED: hold lapsed (15 min)
  PENDING_PAYMENT --> CANCELLED: cancel
  CONFIRMED --> PROCESSING: staff
  CONFIRMED --> CANCELLED: customer or staff
  PROCESSING --> SHIPPED: staff (onHand drops)
  PROCESSING --> CANCELLED: staff
  SHIPPED --> COMPLETED: staff
  COMPLETED --> [*]
  CANCELLED --> [*]
  EXPIRED --> [*]
  REJECTED_OUT_OF_STOCK --> [*]
```

Payment status, independent of the order status:

```mermaid
stateDiagram-v2
  [*] --> PENDING
  PENDING --> SUCCEEDED: online success in hold / staff markCodPaid
  PENDING --> EXPIRED: hold lapsed
  SUCCEEDED --> PARTIALLY_REFUNDED: refundOrder(part)
  SUCCEEDED --> REFUNDED: refundOrder(all) / cancel
  PARTIALLY_REFUNDED --> REFUNDED: refunded in full
```

A failed online attempt is not a payment status: the payment stays `PENDING` and the attempt is appended to `payment.attempts[]`. Reservation: `NONE` → `HELD` (check ok) → `RELEASED` (cancelled / expired) or `CONVERTED` (shipped).

## Non-functional notes
- **Persistence:** the mock database lives in `localStorage` key `shopsphere.mock-db` (cart is a separate key). Clearing site data resets everything.
- **Security (mock):** passwords are salted hashes; the order seal is a checksum against casual edits only. Real price integrity needs the real backend.
- **Accessibility:** the confirm button states why it is disabled (`aria-describedby`); notices are `role="alert"` and receive focus; the dialog traps focus and returns it.
- **Responsive:** one page with four numbered sections and a sticky summary on desktop; at ~390 px the summary collapses to a bottom bar.
- **Clock:** the adapter clock is injectable (`now()`), so tests and the simulation panel can advance time; every read evaluates due transitions lazily.

## Assumptions & open questions
- Assumption: order `EXPIRED` and payment `EXPIRED` happen together (PM assumption in the ticket); expired orders keep the badge "Thanh toán hết hạn".
- Assumption: checkout requires sign-in (PM call; Owner to confirm). Since 0010 the temporary sign-in was replaced by the real mock sign-in/sign-up (phase 4); gate and `next` redirect behave as specified.
- Assumption: the shipping fee ignores the address (rule is by subtotal only).
- Open: server-rendered stock is the catalogue figure; reservations live in `localStorage`, so cards, detail and cart update after hydration and the listing's server-side "còn hàng" filter ignores reservations. A real backend applies reservations server-side.
- Open: the page does not refresh stock when a hold lapses unless something else re-renders.
- Open: the API contract here is a draft; the real backend may choose different transport, field names or error statuses (the HTTP statuses in the API doc are the adapter's mapping, not an agreed backend contract).

## Out of scope
Voucher codes (`discount` is always 0), delivery-time options, invoices, real payment gateways, saving a card, the simulated gateway screens and the ten state banners (0011), the orders list (0013), order detail layout (0014), tracking (0015), real backend calls.

## Glossary
- **Snapshot:** the sealed, self-contained copy of lines, prices, totals and delivery address stored with the order.
- **Hold / reservation:** quantity set aside for an order; Mock Payment holds expire 15 min after creation, COD holds last until shipped or cancelled.
- **Available:** `onHand − active reservations` (never below 0).
- **Quote token:** opaque fingerprint of a priced result used to detect `PRICE_CHANGED`; not a price.

## Related
- API design: [api-design-app.md](api-design-app.md)
- Test cases: [test-cases.md](test-cases.md)
- Next: [backlog 0011](../../backlog/0011-storefront-phase3c-payment-results.md), [bug 0001](../../bugs/0001-cart-emptied-when-order-rejected.md)
