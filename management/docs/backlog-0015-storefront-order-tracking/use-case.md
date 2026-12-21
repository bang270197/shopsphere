# Use cases — Storefront: order tracking screen

**Ticket:** [backlog/0015-storefront-order-tracking.md](../../backlog/0015-storefront-order-tracking.md) · **Surfaces:** app · **Tier:** Light · **Date:** 2026-12-20

## ● Summary
`/don-hang/[ma]/theo-doi` shows a customer where their order is in its delivery. A four-stage progress (confirmed, preparing, shipping, delivered) is drawn only when the order has really entered processing; otherwise the page shows the matching 0011 state banner and a plain "Lịch sử cập nhật" list. Shipping information (carrier, tracking code, estimated date) appears only when staff entered it. Payment status and delivery state are shown separately and never derived from each other.

## ● Actors
- **Customer** — signed in; owns the order.
- **Visitor / other customer** — sign-in redirect or not-found page.
- **Staff (simulated)** — advances the order, enters shipping data and records COD collection through the "Công cụ mô phỏng" panel (mock only; hidden with the real API).

## ● Use cases

Use-case IDs follow [test-cases.md](test-cases.md).

### UC-1 — Follow delivery progress
- **Actor:** Customer · **Preconditions:** session, own order that `canTrackOrder` allows · **Trigger:** "Theo dõi đơn hàng" on the list or detail page.
- **Main flow:** 1. Header: "Theo dõi đơn hàng <mã>", links "Xem chi tiết đơn hàng" and "Quay lại danh sách" (both keep the list filters via `?from=`). 2. The 0011 banner for the current state. 3. Two separate cards "Trạng thái đơn hàng" (badge and placed time) and "Trạng thái thanh toán" (badge, method, notes). 4. When the order is `PROCESSING`, `SHIPPED`, `COMPLETED`, or was cancelled after processing, an ordered-list stepper "Tiến trình giao hàng": 1 "Đơn hàng đã được xác nhận" (CONFIRMED), 2 "Đang chuẩn bị hàng" (PROCESSING), 3 "Đang giao hàng" (SHIPPED), 4 "Giao hàng thành công" (COMPLETED). Each step shows its state in text ("Đã hoàn thành" / "Đang diễn ra" / "Chưa diễn ra") and by icon, the time from the status history (dd/MM/yyyy HH:mm) or "—" when not reached, and a one-sentence description (1 "Cửa hàng đã tiếp nhận và xác nhận đơn hàng của bạn." · 2 "Cửa hàng đang kiểm tra, đóng gói sản phẩm." · 3 "Đơn hàng đã được bàn giao cho đơn vị vận chuyển." · 4 "Bạn đã nhận được hàng. Cảm ơn bạn đã mua sắm!"). The current step has `aria-current="step"`; a completed order shows all four done. Desktop: horizontal row with text under each step; phones: vertical timeline.
- **Alternative flows:** `PENDING_PAYMENT`, `CONFIRMED`, or a cancelled/expired order that never reached processing → **no stage is drawn**, not even as "Chưa diễn ra"; the banner and the "Lịch sử cập nhật" list (label and time per real history entry) are shown instead · the page offers only the pay action (when valid) — cancel stays on the detail page · loading skeleton while reading · read failure → "Không thể tải đơn hàng".
- **Business rules:** no new statuses; delivery state never comes from payment status; times only from history, never estimated; no reviews, returns, complaints, map/GPS, carrier API or push notifications.

```mermaid
flowchart TD
  A[Open /don-hang/ma/theo-doi] --> B{Entered PROCESSING or later?}
  B -- yes --> C[Stepper with 4 stages from history]
  B -- no --> D[State banner + Lịch sử cập nhật]
  C --> E{Cancelled?}
  E -- yes --> F[Reached steps done + one terminal Đã hủy node]
  E -- no --> G[Current step marked, later steps Chưa diễn ra]
```

### UC-2 — See shipping information (only if staff entered it)
- **Actor:** Customer.
- **Main flow:** for `SHIPPED` and `COMPLETED` (and `PROCESSING` when data exists) the card "Thông tin vận chuyển" lists only the fields present: "Đơn vị vận chuyển", "Mã vận đơn" (monospace, with a "Sao chép" button that announces "Đã sao chép" or "Không sao chép được"), "Dự kiến giao" (a date, shown even if already past).
- **Alternative flows:** nothing entered → only "Chưa có thông tin vận chuyển. Chúng tôi sẽ cập nhật ngay khi đơn vị vận chuyển tiếp nhận." · moving to shipped with an empty form generates nothing.
- **Business rules:** app and adapter never generate carrier names, codes or dates; no link to a carrier website; before processing no shipping card exists.

### UC-3 — Cancelled or expired order
- **Actor:** Customer.
- **Main flow (cancelled after processing began):** the reached steps show as done, followed by exactly one terminal node "Đã hủy" ("Đã kết thúc") with the time, who cancelled ("Bạn đã hủy đơn hàng" / "Cửa hàng đã hủy đơn hàng"; "Đơn hàng đã được hủy" if unknown) and the reason when recorded. No upcoming step is drawn.
- **Alternative flows:** cancelled before processing → no stepper; banner "Đơn hàng đã hủy" with who, time and reason, and a history list ending in the cancellation entry · expired (hold lapsed, never processed) → banner "Đơn hàng đã hết hạn", notes "Lý do: Hết thời gian giữ hàng mà chưa thanh toán." and "Đơn hàng không còn hiệu lực nên không thể thanh toán lại.", history list ending in "Đã hết hạn" with its time, no pay button · a paid order that was cancelled shows its refund notes in the payment card (the full refund block is on the detail page).

### UC-4 — Pending-payment / failed-payment order (hold, pay again)
- **Actor:** Customer · **Preconditions:** `PENDING_PAYMENT`, Mock Payment.
- **Main flow:** banner "Đơn hàng đang chờ thanh toán" (or "Thanh toán không thành công" after a failed attempt) with the remaining-hold countdown and "Thanh toán ngay" / "Thanh toán lại" (to the mock gateway) while the hold is valid.
- **Alternative flows:** when the countdown reaches zero the page re-reads by itself, flips to the expired view and the pay button disappears.

### UC-5 — COD order with payment separate
- **Actor:** Customer.
- **Main flow:** a COD order can be `CONFIRMED`, `PROCESSING`, `SHIPPED` or `COMPLETED` while its payment is still "Chờ thanh toán"; the payment card says "Thanh toán khi nhận hàng — số tiền cần thanh toán: …" (or "Cửa hàng chưa ghi nhận khoản thu tiền khi nhận hàng." once completed). Only after staff record the collection ("Xác nhận đã thu tiền COD" in the simulation panel, offered for shipped/completed COD orders) does payment become "Thanh toán thành công". A paid order that is only `CONFIRMED` shows no delivery progress.

### UC-6 — Live refresh
- **Actor:** Customer.
- **Main flow:** while the tab is visible the page re-reads the order every 5 seconds and immediately on focus or when the tab becomes visible; a polite live region (`role="status"`, `aria-live="polite"`) announces "Đơn hàng đã chuyển sang bước: <tên bước>." (or "Trạng thái đơn hàng đã cập nhật: …") when it changes, and stays silent on first render. Nothing is polled while hidden.

### UC-7 — Access control and redirects
- **Actor:** Visitor / other customer.
- **Flows:** signed out → `/dang-nhap?next=<tracking URL, keeping ?from=>` and back after sign-in · another customer's order or an unknown code → "Không tìm thấy đơn hàng" · `PENDING_INVENTORY` and `REJECTED_OUT_OF_STOCK` have no lifecycle to track: the page redirects to the detail page, which explains them.

```mermaid
stateDiagram-v2
  [*] --> NoProgress: PENDING_PAYMENT / CONFIRMED
  NoProgress --> Stage2: staff starts processing
  Stage2 --> Stage3: shipped
  Stage3 --> Stage4: completed
  NoProgress --> Ended: cancelled / expired (history list)
  Stage2 --> Terminal: cancelled (reached steps + Đã hủy)
  Stage4 --> [*]
  Terminal --> [*]
  Ended --> [*]
```

## ● Assumptions & open questions
- Assumption: expiry only happens from `PENDING_PAYMENT`, so an expired order never has stages; the view model's "expired terminal node" branch therefore does not occur in practice and expiry is told by the banner and the history list.
- Assumption: a seeded shipped order's estimated date may already be in the past and is shown as entered.
- Assumption: cancelled-after-processing orders are produced live through the simulation panel (not seeded).
- Open: notifications, delivery-date estimation, carrier integration and a server push channel (polling is the mock-era freshness) are future work.

## ● Out of scope
Reviews, returns/exchanges, complaints, map or live GPS, carrier API, push notifications, delivery-date estimates, admin, backend.

## ● Related
- API design: N/A — consumes [docs/backlog-0010-storefront-phase3b-checkout/api-design-app.md](../backlog-0010-storefront-phase3b-checkout/api-design-app.md) (order model, `getOrder`, `advanceOrder`, `markCodPaid`) and [0013](../backlog-0013-storefront-phase5-order-list/api-design-app.md) (`canTrackOrder`, the `?from=` list filters). 0015 adds `Order.statusHistory`, `cancelledBy`, `expiredReason` in the 0010 model patch and internal pure functions (`trackingViewModel`), but no new interface; `canTrackOrder` and the adapter are unchanged.
- Test cases: [test-cases.md](test-cases.md) · Ticket: [backlog 0015](../../backlog/0015-storefront-order-tracking.md) · Verified by agent: 761 tests / 52 files, build green; PM: lint/test/build exit 0.
- Code tests: `src/features/order/TrackingPage.test.tsx`, `trackingViewModel.test.ts`.
