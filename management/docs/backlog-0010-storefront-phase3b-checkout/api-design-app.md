# API design — Storefront phase 3b: checkout, orders and payments (app, draft contract)

**Ticket:** [backlog/0010-storefront-phase3b-checkout.md](../../backlog/0010-storefront-phase3b-checkout.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-20
**Compatibility:** new (a draft contract; no existing consumer). The backend does not implement it yet. When the `java-api` agent builds the `order` / `payment` / `inventory` modules, this document and the types below are what it must honour or explicitly renegotiate with the Owner.

**Source of truth:** the code. Types in `src/lib/models/order.ts` and `src/lib/models/identity.ts`; functions in `src/lib/api/orders.ts` and `src/lib/api/identity.ts` (re-exported by `src/lib/api/index.ts`); pure engine in `src/lib/api/orderEngine.ts`; pricing in `src/lib/api/pricing.ts`; errors in `src/lib/api/commerceErrors.ts`. All paths are under `projects/shopsphere/frontend`.

## Overview
This is a client-side interface (TypeScript functions on a mock adapter backed by `localStorage`), not an HTTP API. It is the seam where a real HTTP client will later be dropped in (`NEXT_PUBLIC_API_ADAPTER=real`). It serves:
- UC-1, UC-2: session and address-book functions.
- UC-3: `quoteOrder`.
- UC-4, UC-5, UC-6, UC-7, UC-8: `placeOrder`, `getOrder` and the lifecycle functions.

Rules of the money contract (non-negotiable):
1. The client never sends a price. It sends identifiers and intent: `lines: [{ productId, variantSku?, quantity }]`, `addressId`, `paymentMethod`.
2. Quote and order are computed entirely from the catalog inside the adapter; `placeOrder` recomputes everything again and re-validates stock.
3. Money is integer VND (`currency: "VND"`).
4. The order stores a self-contained, sealed snapshot; order screens never read the live catalog or address book.
5. Every function evaluates due transitions first (lazy expiry) and is idempotent on repeat.

Constants: inventory check latency `INVENTORY_CHECK_LATENCY_MS = 1500`; Mock Payment hold `HOLD_DURATION_MS = 15 min`; shipping fee 30.000₫, free when subtotal ≥ 500.000₫; max quantity per line 99; phone `/^0\d{9}$/`; order code `SS` + `yyyymmdd` (Vietnam date, UTC+7) + 4-digit per-day sequence.

## Endpoints / operations
Signatures are TypeScript; all return a `Promise` and fail with an `ApiError` carrying `{ code, message, details }` (see Error model). "Auth" means a signed-in customer session unless stated.

### `quoteOrder(input: QuoteInput): Promise<Quote>`
- **Purpose:** price a basket from the catalog and validate stock; used by checkout to show unit prices, shipping and total.
- **Auth:** none required for pricing; if `addressId` is given a session is required and the address must belong to the user.
- **Request:** `QuoteInput = { lines: OrderLineInput[]; addressId?: string }`; `OrderLineInput = { productId: string; variantSku?: string; quantity: number }` (integer 1–99; repeated product/variant lines are merged; any extra field on a line, such as `price`, is dropped).
- **Response:**
  ```ts
  Quote = {
    lines: PricedLine[]; subtotal: number; shippingFee: number; discount: 0; total: number;
    currency: "VND"; quotedAt: string /* ISO */; quoteToken: string /* opaque fingerprint, not a price */;
  }
  PricedLine = {
    productId; variantSku?; sku /* variant SKU else product SKU */; name; options: Record<string,string>;
    thumbnail: { alt; url?; tone; icon }; listPrice; unitPrice; salePriceApplied?; quantity; lineTotal;
  }
  ```
  `unitPrice` is the variant price if a variant was chosen, else the product price, then the sale price when it is lower than the list price (`salePriceApplied` is present only then). `lineTotal = unitPrice × quantity`; `subtotal = Σ lineTotal`; `shippingFee = 30000` below 500000, else `0`; `total = subtotal + shippingFee − discount`.
- **Errors:** `EMPTY_ORDER`, `INVALID_QUANTITY`, `PRODUCT_NOT_FOUND` (also for a hidden product), `VARIANT_NOT_FOUND` (also for a deactivated variant or a variant missing on a product that needs one), `INVALID_ADDRESS`, `UNAUTHENTICATED` (address given, not signed in), `OUT_OF_STOCK` (details: `{ lines: StockShortage[] }`).
- **Idempotency / side effects:** pure read; no state change.

### `placeOrder(input: PlaceOrderInput): Promise<Order>`
- **Purpose:** create the order in `PENDING_INVENTORY` with an immutable, sealed price snapshot.
- **Auth:** signed-in customer.
- **Request:**
  ```ts
  PlaceOrderInput = {
    lines: OrderLineInput[]; addressId: string; paymentMethod: "COD" | "MOCK_PAYMENT";
    quoteToken?: string;      // fingerprint of the quote the customer saw
    idempotencyKey?: string;  // same key returns the first order
  }
  ```
- **Behaviour:** (1) a repeated `idempotencyKey` returns the stored order; (2) validates the payment method and that `addressId` is one of the user's addresses; (3) recomputes the quote; (4) checks stock against *available* (`onHand − active reservations`); (5) if `quoteToken` is present and differs from the recomputed token, fails with `PRICE_CHANGED` carrying the fresh quote and stores nothing; (6) stores the order (`status PENDING_INVENTORY`, `payment { method, status PENDING, amount = total, attempts [] }`, `reservation NONE`, `shipping { method: "Giao hàng tiêu chuẩn" }`, `statusHistory [{ PENDING_INVENTORY, at, by: "Khách hàng" }]`, `inventoryCheckAt = now + 1.5 s`, seal) and returns a copy.
- **Response:** `Order` (see Data model).
- **Errors:** `UNAUTHENTICATED`, `INVALID_PAYMENT_METHOD`, `INVALID_ADDRESS`, `EMPTY_ORDER`, `INVALID_QUANTITY`, `PRODUCT_NOT_FOUND`, `VARIANT_NOT_FOUND`, `OUT_OF_STOCK` (details `{ lines: StockShortage[] }`), `PRICE_CHANGED` (details `{ quote: Quote }`).
- **Idempotency / side effects:** idempotent per `idempotencyKey`. Increments the per-day order sequence. Holds nothing yet: the reservation is taken when the inventory check passes.

### `getOrder(code: string): Promise<Order>`
- **Purpose:** the signed-in customer's order exactly as stored (the snapshot), with due transitions applied (the inventory check, hold expiry).
- **Auth:** signed-in owner of the order.
- **Response:** `Order`.
- **Errors:** `UNAUTHENTICATED`, `ORDER_NOT_FOUND` (also for another user's order), `SNAPSHOT_TAMPERED` (the seal over code, userId, placedAt, lines, subtotal, shippingFee, discount, total, currency, shippingAddress no longer matches).
- **Idempotency / side effects:** read; state advances only through the lazy transitions.

### `reportPaymentResult(code: string, result: "success" | "failure"): Promise<Order>`
- **Purpose:** the gateway's verdict for a Mock Payment order (stands in for a gateway callback).
- **Auth:** none enforced in the mock (no ownership check, as a callback would have none); the caller is the simulated gateway page.
- **Behaviour:** in `PENDING_PAYMENT` with a live hold: `failure` appends `{ at, result: "FAILED" }` and leaves order `PENDING_PAYMENT` / payment `PENDING` (retry allowed while the hold lasts; the hold is never extended); `success` appends `SUCCEEDED`, sets payment `SUCCEEDED` + `paidAt`, drops `expiresAt` and moves the order to `CONFIRMED`. After expiry or cancellation a `success` is logged once as `LATE_IGNORED` and changes nothing else (the order is not revived). If the payment is already `SUCCEEDED`, `REFUNDED` or `PARTIALLY_REFUNDED` the order is returned unchanged.
- **Errors:** `ORDER_NOT_FOUND`; `ILLEGAL_TRANSITION` (details `{ from, to: "PAYMENT" }`) for a COD order that was never switched, or an order in `PENDING_INVENTORY` / `REJECTED_OUT_OF_STOCK`.
- **Idempotency:** repeating `success` leaves one `SUCCEEDED` attempt; repeated late successes collapse into one `LATE_IGNORED`.

### `switchToCod(code: string): Promise<Order>`
- **Purpose:** while the Mock Payment hold is open the customer pays on delivery instead.
- **Auth:** signed-in owner.
- **Behaviour:** payment method becomes `COD` with `switchedToCodAt`; `expiresAt` is removed (non-expiring hold); order `PENDING_PAYMENT → CONFIRMED`; payment stays `PENDING`.
- **Errors:** `ORDER_NOT_FOUND`; `ILLEGAL_TRANSITION` unless the order is a Mock Payment order in `PENDING_PAYMENT`. Calling it again on an already switched order returns it unchanged.
- **Note:** the contract and engine exist and are tested; the storefront UI has no "Chuyển sang COD" button (not in the Owner's action list).

### `cancelOrder(code: string, reason?: string): Promise<Order>`
- **Purpose:** customer cancellation.
- **Auth:** signed-in owner.
- **Behaviour:** allowed only in `PENDING_PAYMENT` and `CONFIRMED`. Releases the reservation, moves to `CANCELLED`, records `cancelledAt`, `cancelledBy: "customer"` and the trimmed `cancelReason` if any; a payment that `SUCCEEDED` is refunded in full (`refunds[]` gets `{ at, amount, reason: "Hủy đơn hàng" }`, payment `REFUNDED`). Cancelling an already cancelled order is a no-op.
- **Errors:** `ORDER_NOT_FOUND`; `ILLEGAL_TRANSITION` (details `{ from, to: "CANCELLED" }`) from any other status, including `EXPIRED` after the hold lapsed.
- **Idempotency:** yes.

### `advanceOrder(code: string, to: OrderStatus, input?: AdvanceInput): Promise<Order>`
- **Purpose:** staff transition guarded by the state table.
- **Auth:** none enforced in this function; the admin screens apply staff permissions (0017) and use their own wrappers (`orderAdmin`, `fulfilment`).
- **Request:** `AdvanceInput = { carrier?; trackingCode?; estimatedDelivery?: "YYYY-MM-DD"; note?; reason? }`. Fields are stored only when non-empty after trimming; nothing is ever generated or invented. `reason` is used when `to = "CANCELLED"`.
- **Allowed staff transitions:** `PENDING_PAYMENT → CANCELLED`; `CONFIRMED → PROCESSING | CANCELLED`; `PROCESSING → SHIPPED | CANCELLED`; `SHIPPED → COMPLETED`. `SHIPPED` converts the reservation (`reservation: CONVERTED`), raises `db.shipped[key]` by each line quantity (the on-hand decrement) and appends a `SHIPPED` stock movement per line. Moving to the status the order already has is a no-op. Cancelling records `cancelledBy: "staff"`.
- **Errors:** `ORDER_NOT_FOUND`; `ILLEGAL_TRANSITION` (details `{ from, to }`); `VALIDATION_FAILED` (details `{ fields: { estimatedDelivery } }`) for a malformed date.

### `markCodPaid(code: string): Promise<Order>`
- **Purpose:** staff record cash collected on delivery; the only way a COD payment becomes `SUCCEEDED`.
- **Behaviour:** COD orders only, payment `PENDING`, order `SHIPPED` or `COMPLETED`; sets `SUCCEEDED` and `paidAt`. Already `SUCCEEDED` returns unchanged.
- **Errors:** `ORDER_NOT_FOUND`; `ILLEGAL_TRANSITION` (details `{ from, to: "PAYMENT" }`) for a non-COD order or one not yet delivered.

### `refundOrder(code: string, amount: number, reason?: string): Promise<Order>`
- **Purpose:** simulated refund of a paid order.
- **Behaviour:** appends `{ at, amount, reason }` to `refunds`; payment becomes `PARTIALLY_REFUNDED` until the whole amount is returned, then `REFUNDED`. Default reason "Hoàn tiền".
- **Errors:** `ORDER_NOT_FOUND`; `INVALID_REFUND` (non-integer or ≤ 0 amount; nothing refundable; amount above what remains, details `{ amount, remaining }`).

### Supporting operations
| Function | Purpose | Errors |
|---|---|---|
| `listOrders(query?)` (0013) | the customer's orders with filters, tab counts, paging | `UNAUTHENTICATED`, `VALIDATION_FAILED` |
| `claimCartClear(code)` (bug 0001) | one-time claim to remove the order's lines from the cart; returns the lines once, then `null` | `UNAUTHENTICATED`, `ORDER_NOT_FOUND`, `SNAPSHOT_TAMPERED` |
| `fastForward(ms)` | simulation only: moves the adapter clock | `VALIDATION_FAILED` |
| `getSession`, `signUp`, `signIn`, `signOut`, `getProfile`, `updateProfile` | session; phase 4 replaced the 0010 temporary sign-in | `INVALID_CREDENTIALS`, `EMAIL_TAKEN`, `PHONE_TAKEN`, `VALIDATION_FAILED`, `UNAUTHENTICATED` |
| `listAddresses`, `createAddress`, `updateAddress`, `deleteAddress`, `setDefaultAddress` | per-user address book; exactly one default whenever any address exists; deleting the default promotes the oldest | `UNAUTHENTICATED`, `VALIDATION_FAILED` (details `{ fields }`), `INVALID_ADDRESS` (unknown id) |
| `getAvailableUnits` | reservation-aware available quantity | none |

## Sequence diagrams

### Place an order (COD or Mock Payment)
```mermaid
sequenceDiagram
  actor U as Customer
  participant C as Checkout page
  participant A as Adapter (orders)
  participant E as orderEngine
  participant O as Order page
  U->>C: open /thanh-toan
  C->>A: quoteOrder({ lines })
  A-->>C: Quote (+ quoteToken)
  U->>C: choose address, method, Đặt hàng
  C->>A: placeOrder({ lines, addressId, paymentMethod, quoteToken, idempotencyKey })
  A->>E: recompute quote, check stock, compare token
  alt token differs
    E-->>C: PRICE_CHANGED { quote }
    C-->>U: show new total, ask to confirm again
  else stock short now
    E-->>C: OUT_OF_STOCK { lines }
  else ok
    E-->>A: Order PENDING_INVENTORY (sealed snapshot)
    A-->>C: Order
    C->>O: navigate /don-hang/code
    loop every 0.4 s while PENDING_INVENTORY
      O->>A: getOrder(code) (settles due events)
    end
    Note over E: after 1.5 s: check available vs lines
    alt shortage
      E-->>O: REJECTED_OUT_OF_STOCK + shortages
    else COD
      E-->>O: CONFIRMED (hold, no expiry)
    else Mock Payment
      E-->>O: PENDING_PAYMENT (hold until placedAt + 15 min)
    end
    O->>A: claimCartClear(code) when accepted (once)
  end
```

### Mock Payment result and expiry
```mermaid
sequenceDiagram
  actor U as Customer
  participant G as Gateway page
  participant A as Adapter
  U->>G: Thanh toán ngay (from order page)
  alt failure
    G->>A: reportPaymentResult(code, "failure")
    A-->>G: PENDING_PAYMENT, attempts [FAILED]
  else success inside hold
    G->>A: reportPaymentResult(code, "success")
    A-->>G: CONFIRMED, payment SUCCEEDED
  else hold lapsed
    Note over A: lazy settle: EXPIRED, payment EXPIRED, hold released
    G->>A: reportPaymentResult(code, "success")
    A-->>G: unchanged, attempt LATE_IGNORED
  end
```

## Data model
`Order` (stored in the mock db; `db.orders`, `db.orderSeq`, `db.idempotency`, `db.shipped`):

```mermaid
erDiagram
  ORDER ||--|{ PRICED_LINE : "snapshot lines"
  ORDER ||--|| ADDRESS_SNAPSHOT : shippingAddress
  ORDER ||--|| PAYMENT : payment
  ORDER ||--o{ REFUND : refunds
  ORDER ||--|{ STATUS_CHANGE : statusHistory
  PAYMENT ||--o{ PAYMENT_ATTEMPT : attempts
  ORDER {
    string code "SS+yyyymmdd+4 digits"
    string userId
    string status "OrderStatus"
    string placedAt
    int subtotal
    int shippingFee
    int discount
    int total
    string currency "VND"
    string seal "checksum of the snapshot"
    string reservation "NONE HELD RELEASED CONVERTED"
    string expiresAt "Mock hold end"
    string inventoryCheckAt "while PENDING_INVENTORY"
    string cancelReason
    string cancelledAt
    string cancelledBy "customer or staff"
    string expiredReason "HOLD_LAPSED"
    bool cartCleared
  }
  PRICED_LINE {
    string productId
    string variantSku
    string sku
    string name
    json options
    json thumbnail "alt url tone icon"
    int listPrice
    int unitPrice
    int salePriceApplied
    int quantity
    int lineTotal
  }
  PAYMENT {
    string method "COD or MOCK_PAYMENT"
    string status "PENDING SUCCEEDED EXPIRED REFUNDED PARTIALLY_REFUNDED"
    int amount
    string paidAt
    string switchedToCodAt
  }
  PAYMENT_ATTEMPT { string at string result "FAILED SUCCEEDED LATE_IGNORED" }
  REFUND { string at int amount string reason }
  STATUS_CHANGE { string status string at string by }
  ADDRESS_SNAPSHOT { string recipient string phone string label string street string ward string district string province string fullAddress }
```

Further `Order` fields: `shipping?: { method, carrier?, trackingCode?, estimatedDelivery?, note? }` (`method` set at placement to "Giao hàng tiêu chuẩn"; the rest only if staff supplied it; `note` is back-office only), `activity?: OrderActivity[]` (staff actions that are not status changes, 0022), `shortages?: StockShortage[]` (`{ productId, variantSku?, name, requested, available }`, set on `REJECTED_OUT_OF_STOCK`), `updatedAt`. `StatusChange.by` ("Hệ thống", "Khách hàng" or a staff name) is back-office only; customer screens never read it.

Enums (codes are technical references; customer screens show the Vietnamese labels from `src/lib/labels/vi.ts`, and a test asserts no raw code is rendered):
- `OrderStatus`: `PENDING_INVENTORY` (Đang kiểm tra tồn kho), `PENDING_PAYMENT` (Chờ thanh toán), `CONFIRMED` (Đã xác nhận), `PROCESSING` (Đang xử lý), `SHIPPED` (Đang giao hàng), `COMPLETED` (Đã hoàn thành), `CANCELLED` (Đã hủy), `EXPIRED` (Đã hết hạn), `REJECTED_OUT_OF_STOCK` (Bị từ chối do hết hàng).
- `PaymentStatus`: `PENDING`, `SUCCEEDED`, `EXPIRED`, `REFUNDED`, `PARTIALLY_REFUNDED`. `PaymentMethod`: `COD`, `MOCK_PAYMENT`.
- `StockStatus` (from `getStockStatus(available)`, in `src/lib/stock.ts`): `IN_STOCK`, `LOW_STOCK`, `OUT_OF_STOCK`.

Snapshot rule: the seal covers `code, userId, placedAt, lines, subtotal, shippingFee, discount, total, currency, shippingAddress`. Status, payment, refunds, shipping, reservation, `cartCleared` are mutable and outside the seal.

Address (`src/lib/models/identity.ts`): `{ id, label: "Nhà riêng" | "Văn phòng", recipient, phone, provinceCode, districtCode, wardCode, province, district, ward, street, isDefault, createdAt }`. Province/district/ward come from a small static dataset (Hà Nội, TP. Hồ Chí Minh, Đà Nẵng, Cần Thơ, Hải Phòng).

Persistence: `localStorage` key `shopsphere.mock-db`; storage that is garbage falls back to a fresh seeded state.

## Error model
Shape: `{ code: CommerceErrorCode, message: string (Vietnamese), details?: unknown }`, thrown as `ApiError(status, body)` by `commerceError(code, message, details)`. The HTTP status is the adapter's mapping and is only a suggestion for a real backend.

| Code | Status | Details | When |
|---|---|---|---|
| `UNAUTHENTICATED` | 401 | none | no session |
| `INVALID_CREDENTIALS` | 401 | none | wrong email/phone or password (never says which) |
| `EMAIL_TAKEN`, `PHONE_TAKEN` | 409 | `{ fields }` | sign-up / profile |
| `VALIDATION_FAILED` | 422 | `{ fields: Record<field, message> }` | bad address, profile, date range, clock value |
| `EMPTY_ORDER` | 422 | none | no lines |
| `INVALID_QUANTITY` | 422 | `{ productId, quantity }` | not an integer 1–99 (merged lines too) |
| `PRODUCT_NOT_FOUND` | 404 | `{ productId }` | unknown or hidden product |
| `VARIANT_NOT_FOUND` | 404 | `{ productId, variantSku? }` | variant missing, deactivated or required but absent |
| `OUT_OF_STOCK` | 409 | `{ lines: StockShortage[] }` | requested above available |
| `PRICE_CHANGED` | 409 | `{ quote: Quote }` | `quoteToken` differs from the recomputed token |
| `INVALID_ADDRESS` | 422 | `{ addressId }` | address not the user's |
| `INVALID_PAYMENT_METHOD` | 422 | `{ paymentMethod }` | not `COD` / `MOCK_PAYMENT` |
| `ORDER_NOT_FOUND` | 404 | `{ code }` | unknown or not the user's |
| `ILLEGAL_TRANSITION` | 409 | `{ from, to: OrderStatus \| "PAYMENT" }` | action not allowed from the current status |
| `INVALID_REFUND` | 422 | `{ amount, remaining? }` | bad amount or nothing refundable |
| `SNAPSHOT_TAMPERED` | 500 | `{ code }` | seal mismatch |

Codes added by later tickets (`FORBIDDEN`, `ACCOUNT_DISABLED`, `SLUG_TAKEN`, `SKU_TAKEN`, `CATEGORY_NOT_EMPTY`, `BELOW_RESERVED`, `LAST_ADMIN`, `CANNOT_MODIFY_SELF`) belong to the admin area and are not part of the checkout contract.

## Third-party integrations
N/A. "Mock Payment" is a local simulation (`/thanh-toan/cong-thanh-toan/[ma]`, ticket 0011); no real gateway, no card data, no external call.

## Traceability — use case → operation → test
Test paths are under `projects/shopsphere/frontend/src`. Lines are the `describe`/`it` start lines at the time of writing.

| Use case | Operation | Test (`file:line`) | Result |
|---|---|---|---|
| UC-1 | guards, session | `features/checkout/guards.test.ts:6-17`; `features/checkout/CheckoutPage.test.tsx:42,49,54` (signed-out, empty cart, unavailable line) | pass (suite green) |
| UC-2 | `listAddresses`, `createAddress`, `updateAddress`, `deleteAddress`, `setDefaultAddress` | `features/checkout/CheckoutPage.test.tsx:208,223,232,257,268,276,290` (validation, phone format, add, edit, default, delete selected, Escape); `lib/api/identity.test.ts` | pass |
| UC-3 | `quoteOrder`, `buildQuote` | `lib/api/pricing.test.ts:16,29,35,45,56,64`; `features/checkout/CheckoutPage.test.tsx:65,94,103` | pass |
| UC-4 | `placeOrder`, `getOrder`, `claimCartClear` | `lib/api/orders.test.ts:87,102,120,212`; `features/checkout/CheckoutPage.test.tsx:118,165,182,194`; `features/order/OrderPage.test.tsx:34` | pass |
| UC-5 | `placeOrder` (Mock), `getOrder` | `lib/api/orders.test.ts:220`; `features/checkout/CheckoutPage.test.tsx:131`; `features/order/OrderPage.test.tsx:45`; `lib/api/orders.test.ts:247` (reservation-aware stock) | pass |
| UC-6 | inventory check | `lib/api/orders.test.ts:127,227`; `features/order/OrderView.test.tsx:125`; `features/order/OrderFlows.test.tsx:136` | pass |
| UC-7 | `pickLine`, `verifySeal` | `lib/api/pricing.test.ts:70`; `lib/api/orders.test.ts:159,169`; `features/checkout/CheckoutPage.test.tsx:151` | pass |
| UC-8 | `getOrder` | `lib/api/orders.test.ts:183,195`; `features/order/OrderView.test.tsx:135,150,161`; `features/checkout/CheckoutPage.test.tsx:303` | pass |
| UC-1..8 (cross) | no raw codes, two badges | `features/order/OrderView.test.tsx:43,56,81` | pass |
| Lifecycle | `advanceOrder`, `reportPaymentResult`, `switchToCod`, `cancelOrder`, `markCodPaid`, `refundOrder` | `lib/api/orders.test.ts:310,382,403,435,502,526,558` | pass |

Counts recorded in the tickets: 0010 closed with 352 tests / 25 files; the suite is larger now (445 / 33 files at bug 0001) because later tickets added to it.

## Compatibility & migration
- Nothing existed before; no consumer breaks. Later tickets extend, not change, these shapes (0011: `availableActions`, view models; 0013: `listOrders`; 0017+: staff wrappers; `Order.cartCleared`, `StatusChange.by`, `activity`, `shipping.note` are additive and optional).
- **For the real backend:** keep `quoteOrder` and `placeOrder` accepting identifiers only and recompute on the server; keep `quoteToken` (or an equivalent version/ETag) so a price change is reported as `PRICE_CHANGED` with the new quote; make `placeOrder` idempotent; run the inventory check asynchronously and expose the intermediate `PENDING_INVENTORY`; enforce ownership on every read; decide where `reportPaymentResult` is authenticated (real gateway webhook with signature verification, deduplicated by event id, late success after expiry logged and refunded). The adapter's clock is injectable and "server time" must be supplied by a real adapter (the countdown follows the adapter clock).
- Feature flag: `NEXT_PUBLIC_API_ADAPTER` (`mock` default; `real` hides all mock-only tools).
- Rollback: mock only; clearing `localStorage` resets state.

## Assumptions & open questions
- The error `status` numbers and the function-per-endpoint shape are the adapter's choice, not an agreed REST contract. Open for the Owner/`java-api`: HTTP routes, auth scheme, pagination for lists.
- `reportPaymentResult` and `advanceOrder` carry no authorization in this layer. Real endpoints must authenticate the gateway and enforce staff permissions.
- `refundOrder` default reason text is Vietnamese ("Hoàn tiền"); a real backend may want reason codes.
- Open: how reservations are exposed to server-rendered listings (today the listing's "còn hàng" filter ignores them).

## Verification
- Recorded in the ticket (agent): `tsc` 0; lint clean; 352 tests / 25 files; `next build` 22 pages; headless-Chrome run of the COD and Mock Payment paths; tamper test (a cart line with `price`/`unitPrice`/`total` still gave 898.000₫; an edited stored `total` is refused with `SNAPSHOT_TAMPERED`). PM re-ran lint, tests (352 passed) and build (exit 0).
- Recorded at bug 0001 (latest run in the tickets): `npm run lint` exit 0; `npm test` 33 files / 445 passed; `npm run build` exit 0.
- This documentation pass read the final code and the tests listed above; it did not re-run the suite. Formal QA (`qa-report.md`) is pending.
