# API design — Storefront: customer order list (app)

**Ticket:** [backlog/0013-storefront-phase5-order-list.md](../../backlog/0013-storefront-phase5-order-list.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-20
**Compatibility:** backward-compatible change (adds `listOrders` and its types to the 0010 order contract; no existing operation changed). Draft contract for the real backend.

## Overview
Introduces `listOrders(query)` and the URL query-string contract of `/don-hang`. Serves UC-1 (list and card data), UC-2 (tab counts), UC-3 (`q`), UC-4 (status, payment status, date range), UC-5 (`canTrackOrder`), UC-6 (`overall`, paging). Implementation: `lib/api/orders.ts` calls the pure `orderListQuery` in `lib/api/orderList.ts`.

## Endpoints / operations

### `listOrders(query?: OrderListQuery): Promise<OrderListResult>`
- **Purpose:** the signed-in customer's orders, filtered, counted, sorted and paged.
- **Auth:** valid session; only orders with `userId` = the session user are considered.
- **Request (`OrderListQuery`, all optional, combined with AND):**

| Field | Type | Rule |
|---|---|---|
| `q` | string | order code fragment; case-insensitive; all whitespace ignored (`normalizeCodeQuery`) |
| `statuses` | `OrderStatus[]` | include these order statuses; empty/absent = all nine |
| `paymentStatuses` | `PaymentStatus[]` | matched against the status the customer is shown (`shownPaymentStatus`); orders showing "no payment" never match |
| `from`, `to` | `YYYY-MM-DD` | inclusive, Vietnam (UTC+7) calendar day of `placedAt`; each must be a real date; `from ≤ to` |
| `offset` | integer ≥ 0 | default 0 |
| `limit` | integer ≥ 1 | default 10 (`DEFAULT_PAGE_SIZE`) |

- **Response (`OrderListResult`):**
```ts
{
  items: Order[];          // newest first by placedAt (ties: code descending), after filters, one page; full snapshot incl. lines[].name/quantity/thumbnail
  total: number;           // matches before paging
  tabCounts: { all: number; byStatus: Record<OrderStatus, number> }; // every filter except `statuses`; all nine statuses counted 1:1
  overall: number;         // all the customer's verified orders, ignoring filters (tells "no orders" from "no match")
  unverified: number;      // orders left out because the stored seal failed
}
```
- **Errors:** `UNAUTHENTICATED` (no session) · `VALIDATION_FAILED` with `details.fields`: `from` / `to` ("Ngày bắt đầu không hợp lệ." / "Ngày kết thúc không hợp lệ."), `to` ("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc."), `limit` ("Số đơn hàng mỗi trang không hợp lệ." for a bad offset/limit).
- **Idempotency / side effects:** read-only apart from the lazy transitions every order read applies first (a lapsed Mock Payment hold becomes `EXPIRED`). Returns clones; mutating a result never changes storage. Ordering is stable; paging is offset/limit.

### Pure helpers (stable contract for the screens)
- `canTrackOrder(order): boolean` (`lib/orderRules.ts`) — true for `PENDING_PAYMENT`, `CONFIRMED`, `PROCESSING`, `SHIPPED`, `COMPLETED`, `CANCELLED`, `EXPIRED`; false for `PENDING_INVENTORY`, `REJECTED_OUT_OF_STOCK`. The single source for list, detail (`availableActions`) and tracking.
- `shownPaymentStatus(order): PaymentStatus | null` — `null` when the order is `CANCELLED` or `REJECTED_OUT_OF_STOCK` and its payment is still `PENDING` (UI: "Không phát sinh thanh toán"); otherwise the stored status (an `EXPIRED` order keeps `EXPIRED`).
- `orderListQuery(orders, query, unverified)`, `tabCounts`, `sortNewestFirst`, `assertValidDateRange`, `vnDay`, `isIsoDate`.

### URL contract of `/don-hang` (`features/order/orderListUrl.ts`)
Defaults are omitted. Unknown or malformed values fall back to the default.

| Param | Meaning | Values |
|---|---|---|
| `ma` | order-code search | free text, trimmed, ≤ 40 chars |
| `tab` | tab (one status) | `da-xac-nhan`, `cho-thanh-toan`, `dang-xu-ly`, `dang-giao-hang`, `da-hoan-thanh`, `da-huy`; absent = Tất cả. The three tab-less status tokens are not valid tabs |
| `tt_don` | order-status filter, only when no tab | `kiem-tra-ton-kho`, `cho-thanh-toan`, `da-xac-nhan`, `dang-xu-ly`, `dang-giao-hang`, `da-hoan-thanh`, `da-huy`, `het-han`, `bi-tu-choi-het-hang` |
| `tt_tt` | payment-status filter | `cho-thanh-toan` (PENDING), `thanh-cong` (SUCCEEDED), `het-han` (EXPIRED), `da-hoan-tien` (REFUNDED), `hoan-mot-phan` (PARTIALLY_REFUNDED) |
| `tu`, `den` | placed-date range | `YYYY-MM-DD`; `tu > den` → both ignored and flagged (`dateRangeInvalid`) |
| `trang` | paging | integer 1–50; page N shows the first N×10 orders |

`toListQuery(state)` maps it to `OrderListQuery` (`offset: 0`, `limit: page × 10`; tab status wins over `tt_don`). Any change resets `trang` unless it sets it; choosing a tab drops `tt_don`.
Detail and tracking links: `/don-hang/<mã>?from=<list query string, URL-encoded>` and `/don-hang/<mã>/theo-doi?from=…`; the back link rebuilds the list URL by re-parsing `from` as list filters only (anything else is dropped).

## Sequence diagram
```mermaid
sequenceDiagram
  actor U as Customer
  participant P as OrderListPage
  participant H as useOrderList
  participant A as listOrders (adapter)
  participant S as Browser storage
  U->>P: opens /don-hang?tab=da-huy&ma=ss
  P->>P: parseOrderListSearch → toListQuery
  P->>H: query
  H->>A: listOrders({q, statuses, …, offset 0, limit 10})
  A->>S: load db (lazy expiry applied)
  A->>A: keep own orders, verify seals, filter, count, sort, page
  alt invalid date range
    A-->>H: 422 VALIDATION_FAILED
  else no session
    A-->>H: 401 UNAUTHENTICATED
    H-->>P: unauthenticated → replace /dang-nhap?next=…
  else ok
    A-->>H: {items, total, tabCounts, overall, unverified}
    H-->>P: ready
    P-->>U: tabs with counts, chips, cards, "Đang hiển thị X / Y"
  end
  Note over H,A: re-reads on any db change and when the earliest held order expires
```

## Data model
No schema change. Reads `Order` (0010): `code`, `placedAt`, `status`, `payment.{method,status}`, `total`, `lines[].{name,quantity,thumbnail}`, `statusHistory`, `seal`. `OrderLine.thumbnail` is `LineThumbnail { alt, url?, tone, icon }` (carried in the snapshot so an order never depends on the live catalog). Mock-db additions: `demoSeeded` flag and `seedIfNeeded` seed the demo user's 15 orders once (`lib/api/demoOrders.ts`); the clock seam is `lib/api/clock.ts`/`runtime`.

## Error model
Shared commerce errors (`{ code, message, details }`, see [0012 API design](../backlog-0012-storefront-phase4-customer-account/api-design-app.md)); this operation raises `UNAUTHENTICATED` and `VALIDATION_FAILED` only. The screen maps any other failure to "Không thể tải đơn hàng".

## Third-party integrations
N/A.

## Traceability — use case → operation → test
| Use case | Operation | Test | Result |
|---|---|---|---|
| UC-1 | `listOrders`, `OrderCard` | `src/lib/api/orderList.test.ts:27,96–160` · `src/features/order/OrderListPage.test.tsx:34,42` · `src/lib/api/demoOrders.test.ts:21` | pass |
| UC-2 | `tabCounts`, `OrderListTabs` | `orderList.test.ts:74` · `OrderListPage.test.tsx:95,107` · `orderListUrl.test.ts:48,56` | pass |
| UC-3 | `q` | `orderList.test.ts:35` · `OrderListPage.test.tsx:119` | pass |
| UC-4 | `statuses`, `paymentStatuses`, `from`/`to` | `orderList.test.ts:42,46,54,63,69` · `orderListUrl.test.ts:63,69,84,96,109` · `OrderListPage.test.tsx:129,139,147,160` | pass |
| UC-5 | `canTrackOrder`, `trackingHref`, `orderDetailHref` | `src/lib/orderRules.test.ts:6` · `OrderListPage.test.tsx:57,81` | pass |
| UC-6 | `overall`, paging, empty states | `orderList.test.ts:86,104` · `OrderListPage.test.tsx:65,72,168,177,185` | pass |

## Compatibility & migration
Additive: `OrderListQuery`, `OrderListResult`, `listOrders`, `canTrackOrder`, `shownPaymentStatus`. `availableActions` (0011) now delegates to `canTrackOrder`, so the track action also shows for `PENDING_PAYMENT`, `EXPIRED`, `CANCELLED` (resolves the 0011 conflict). `trang=N` semantics are "first N×10 orders", not an offset page. No data migration; the demo user's orders are written once into the mock db.

## Assumptions & open questions
- Assumption: a real backend returns `tabCounts` in the same call (or a dedicated count endpoint, candidate).
- Open: server-side seal verification does not exist; `unverified` is a mock-adapter safeguard.
- Open: page-based paging via `limit = page × 10` re-reads from offset 0; a cursor API would change the URL semantics.

## Verification
- Agent: `tsc` 0 · lint clean · 644 tests / 47 files · build green · browser run 37 checks, console clean.
- PM (independent): `npm run lint` exit 0 · `npm test` 47 files / 644 passed · `npm run build` exit 0.
- Doc cross-check on 2026-12-20 against `lib/api/orderList.ts`, `lib/api/orders.ts`, `lib/orderRules.ts`, `lib/models/order.ts` (OrderListQuery/OrderListResult), `features/order/orderListUrl.ts`.
