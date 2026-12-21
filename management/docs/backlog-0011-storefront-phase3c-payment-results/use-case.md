# Use cases — Storefront phase 3c: order-state screens, simulated gateway, state gallery

**Ticket:** [backlog/0011-storefront-phase3c-payment-results.md](../../backlog/0011-storefront-phase3c-payment-results.md) · **Surfaces:** app · **Tier:** Light · **Date:** 2026-12-20
**Test cases:** [test-cases.md](test-cases.md) · **API design:** N/A — consumes [docs/backlog-0010-storefront-phase3b-checkout/api-design-app.md](../backlog-0010-storefront-phase3b-checkout/api-design-app.md) (no new interface; no engine or contract change in this ticket).

> Written from the code as it stands today. Later tickets reshaped the order page around this work (0013 list and shared `canTrackOrder`, 0014 detail layout, 0015 tracking); this document describes what 0011 built and notes where a later ticket changed it.

## Summary
The order page shows exactly one of ten honest states (checking stock, awaiting payment, payment failed, expired, rejected, confirmed, processing, shipped, completed, cancelled), produced by one pure function `orderStateViewModel(order, nowMs)` and drawn by one `OrderStateBanner`. This ticket also adds the simulated payment gateway, a hold countdown that flips the page to "expired" by itself, a dev/mock-only "Công cụ mô phỏng" panel to drive time, staff steps and refunds, and a dev-only gallery of all ten states. No business rule is implemented in the UI; the state machine, reservations and money rules are ticket 0010.

## Actors
- **Customer:** pays at the simulated gateway, retries, cancels, reads the state of their order.
- **Staff (simulated):** moves an order through processing, shipping and completion; records COD cash. In this ticket staff are played by the simulation panel; the real admin screens came later.
- **Simulated gateway:** the page that returns a success or failure verdict for a Mock Payment order.
- **Reviewer / tester (Owner, QA):** uses the panel and the gallery; both are unavailable in a production build.

## Owner rules every state obeys
1. Order status and payment status are always two separate cards/badges under their own headings ("Trạng thái đơn hàng", "Trạng thái thanh toán").
2. Delivery status is never inferred from payment status (a paid `CONFIRMED` order shows no delivery progress; a `COMPLETED` COD order keeps the payment exactly as stored).
3. Delivery progress ("Tiến trình giao hàng") appears only when the order really entered processing or shipping (`PROCESSING`, `SHIPPED`, `COMPLETED`, or a cancelled order whose history reached `PROCESSING` or later; then only the steps reached).
4. No review, return/exchange (đổi trả) or complaint feature or button in the order screens; no raw enum code in customer text.

## Use cases

### UC-1 — Pay a Mock Payment order at the simulated gateway (success)
- **Actor:** Customer · **Preconditions:** order `PENDING_PAYMENT`, hold still valid (state 2) · **Trigger:** "Thanh toán ngay" on the order page.
- **Main flow:** 1. The link opens `/thanh-toan/cong-thanh-toan/<code>`. 2. The page is headed "Cổng thanh toán mô phỏng — không phát sinh giao dịch thật" and shows the order code, the amount from the order snapshot, a live mm:ss "Giữ hàng còn lại" countdown and three actions: "Thanh toán thành công", "Thanh toán thất bại", "Hủy và quay lại". There are no card fields. 3. "Thanh toán thành công" calls `reportPaymentResult(code, "success")` and navigates to the order page. 4. The order is `CONFIRMED`, payment `SUCCEEDED`; the banner says "Đặt hàng thành công" with "Thanh toán thành công — cảm ơn bạn" and "Cửa hàng sẽ sớm bắt đầu xử lý đơn hàng"; no delivery progress.
- **Alternative / error flows:**
  - The order is not `PENDING_PAYMENT` (confirmed, checking stock, expired, unknown code, error) → the page redirects to the order page (`/don-hang/<code>`); signed out → sign-in with `next` back to the gateway.
  - "Hủy và quay lại" is a plain link to the order page: nothing is cancelled, the hold continues, the order stays `PENDING_PAYMENT`.
  - The hold reaches zero while the gateway is open → the page re-reads the order and leaves for the (now expired) order page.
  - A success pressed after the hold lapsed is ignored by the adapter (UC-3).
- **Postconditions:** order `CONFIRMED`; the hold no longer expires.
- **Business rules:** the gateway is reachable only for `PENDING_PAYMENT`; labelled as a simulation; amount is the stored snapshot total.

```mermaid
flowchart TD
  A[Order page: Đơn hàng đang chờ thanh toán] -->|Thanh toán ngay| B[Gateway page]
  B -->|Thanh toán thành công| C[reportPaymentResult success]
  C --> D[Order page: Đặt hàng thành công, payment Thanh toán thành công]
  B -->|Hủy và quay lại| A
  B -->|status not PENDING_PAYMENT| E[Redirect to order page]
```

### UC-2 — Payment fails, retry within the hold
- **Actor:** Customer · **Preconditions:** as UC-1 · **Trigger:** "Thanh toán thất bại" at the gateway.
- **Main flow:** 1. `reportPaymentResult(code, "failure")` records an attempt `FAILED`; order stays `PENDING_PAYMENT`, payment stays `PENDING` (a failed attempt is not a payment status). 2. Back on the order page the banner is state 3: "Thanh toán không thành công" and "Đơn hàng vẫn được giữ trong N phút, bạn có thể thanh toán lại." with the countdown; the payment card notes the time of the last failed attempt. 3. Actions: "Thanh toán lại" and "Hủy đơn hàng". 4. "Thanh toán lại" returns to the gateway; success confirms the order as in UC-1.
- **Alternative / error flows:** the hold lapses before the retry → UC-3. If the minutes left reach zero before the page re-reads, the banner says the hold has ended and is updating.
- **Postconditions:** attempts logged in `payment.attempts[]`; the hold is never extended.
- **Business rules:** retry is allowed only while the hold is valid; the "pay" action is hidden (not disabled) the instant the hold reaches zero.

```mermaid
flowchart TD
  A[Gateway] -->|Thanh toán thất bại| B[attempt FAILED, still PENDING_PAYMENT]
  B --> C[State 3: Thanh toán không thành công + countdown]
  C -->|Thanh toán lại| A
  C -->|Hủy đơn hàng| X[UC-6]
  C -->|hold reaches 0| E[UC-3]
```

### UC-3 — Hold expires; order expires; late payment is ignored
- **Actor:** System, Customer · **Preconditions:** Mock Payment order in `PENDING_PAYMENT` (state 2 or 3) · **Trigger:** 15 minutes after creation (or "Tua nhanh 15 phút" in the panel).
- **Main flow:** 1. The countdown hook follows the adapter clock and calls `onElapsed` once at zero; the page re-reads the order. 2. The adapter has expired it: order `EXPIRED`, payment `EXPIRED`, reservation released, `expiredReason = HOLD_LAPSED`. 3. The page flips by itself to state 4: "Đơn hàng đã hết hạn" with "Thanh toán đã hết hạn. Hàng đã được nhả về kho." The payment badge "Thanh toán hết hạn" stays; there is no countdown and no pay button.
- **Alternative / error flows:** a successful transaction that arrives afterwards ("Gửi giao dịch thành công đến muộn" in the panel, or a success pressed at an old gateway tab) is logged once as `LATE_IGNORED`; the order stays `EXPIRED`, and the banner adds that the money "sẽ được hoàn lại (mô phỏng)". The notice shows on `EXPIRED` orders only. Cancelling after the hold lapsed is refused with a message that the hold has ended.
- **Postconditions:** terminal `EXPIRED` order; availability back to the catalogue figure.
- **Business rules:** an expired order is never revived by a late success; order `EXPIRED` and payment `EXPIRED` happen together.

```mermaid
flowchart TD
  A[State 2 or 3 with countdown] -->|zero| B[page re-reads order]
  B --> C[State 4: Đơn hàng đã hết hạn]
  C -->|late success arrives| D[attempt LATE_IGNORED, still expired, notice: hoàn tiền mô phỏng]
```

### UC-4 — Order rejected for stock (reason table)
- **Actor:** System · **Preconditions:** inventory check found a shortage (0010 UC-6) · **Trigger:** opening the order.
- **Main flow:** 1. State 5: "Không thể đặt hàng do không đủ tồn kho" and "Bạn chưa bị tính tiền." 2. A table lists each stored shortage line with columns "Bạn yêu cầu" and "Hiện có". 3. The payment card shows "Không phát sinh thanh toán". 4. Only navigation: "Quay lại giỏ hàng" and "Quay lại danh sách đơn hàng". (0011 also built a "Tiếp tục mua sắm" link in `availableActions`; since 0014 the order page filters it out in `orderDetailViewModel.ts:114`, so it no longer appears on the page, though the state-model output and gallery still carry it.) No delivery progress and no "Điều chỉnh theo tồn kho", "Đặt lại" or "Chuyển sang COD" buttons.
- **Alternative / error flows:** none; the table lists only the shortage lines the engine stored.
- **Postconditions:** the cart is intact (bug 0001), so the link back lands on the customer's cart.
- **Business rules:** always a clear per-line reason, never a generic error.

```mermaid
flowchart LR
  R[REJECTED_OUT_OF_STOCK] --> T[Table: line, requested, available]
  R --> P[Payment: Không phát sinh thanh toán]
  R --> N[Back to cart / back to orders]
```

### UC-5 — Staff progress shown to the customer (processing → shipped → completed)
- **Actor:** Staff (simulated by the panel), Customer · **Preconditions:** order `CONFIRMED` · **Trigger:** staff step.
- **Main flow:** 1. "Chuyển sang Đang xử lý" → state 7 "Đơn hàng đang được xử lý": delivery progress appears with stage 2 current ("Đang chuẩn bị hàng"). 2. The handover form ("Chuyển sang Đang giao hàng") has optional carrier, tracking code and estimated date; the order moves to `SHIPPED` → state 8 "Đơn hàng đang được giao": stage 3 current, and shipping information only for the fields staff entered. Physical stock (`onHand`) drops by the ordered quantity now, the reservation becomes converted. A COD payment card still says pending ("Chờ thanh toán", pay on delivery). 3. "Chuyển sang Đã hoàn thành" → state 9 "Đơn hàng đã hoàn thành": all stages done; the payment card is exactly as stored (COD stays pending until "Xác nhận đã thu tiền COD" is used, which sets it to succeeded without changing the order status). No review or return button.
- **Alternative / error flows:** a handover with every field empty stores only `{ method }`; nothing is invented. A paid order that staff cancel after processing began shows only the steps reached and the refund state. The panel also offers "Cửa hàng hủy đơn" and "Hoàn tiền toàn bộ / một phần".
- **Postconditions:** order status history and shipping data as entered; `onHand` changed only at `SHIPPED`.
- **Business rules:** delivery progress only for processing and later (Owner rule 3); payment never decides delivery (rule 2). 0013 later made the "Theo dõi đơn hàng" action follow the shared `canTrackOrder` (every status except checking-stock and rejected).

```mermaid
flowchart LR
  A[CONFIRMED: no delivery progress] -->|staff| B[PROCESSING: stage 2]
  B -->|staff + optional carrier, code, date| C[SHIPPED: stage 3, onHand drops]
  C -->|staff| D[COMPLETED: all stages done]
  D -->|markCodPaid, COD only| E[Payment: Thanh toán thành công]
```

### UC-6 — Customer cancels an order
- **Actor:** Customer · **Preconditions:** order `PENDING_PAYMENT` with a live hold, or `CONFIRMED` · **Trigger:** "Hủy đơn hàng".
- **Main flow:** 1. A dialog "Hủy đơn hàng này?" says the order is cancelled and the held stock released (and, if paid, that the money is refunded, simulated). 2. Optional reasons: "Đổi ý", "Đặt nhầm sản phẩm", "Tìm được giá tốt hơn", "Lý do khác" (with a free-text box up to 200 characters). 3. Confirm calls `cancelOrder`; a toast "Đã hủy đơn hàng" appears. 4. State 10 "Đơn hàng đã hủy" shows who ("Bạn đã hủy đơn hàng"), when and the reason; the payment card shows the refund state if it was paid, else "Không phát sinh thanh toán". An order never processed gets a plain "Lịch sử cập nhật" list, never a delivery progress.
- **Alternative / error flows:** the order moved on meanwhile (staff started processing, or the hold lapsed) → the dialog explains the refusal ("Đơn hàng đã chuyển sang bước xử lý nên không thể hủy." / the hold ended) and the page re-reads the order. "Giữ đơn hàng" closes the dialog.
- **Postconditions:** `CANCELLED`, `cancelledBy = customer`, reservation released.
- **Business rules:** customers cannot cancel from `PROCESSING` or later; the button is absent there (hidden, not disabled).

```mermaid
flowchart TD
  A[Hủy đơn hàng] --> B[Dialog: optional reason]
  B -->|Giữ đơn hàng| X[Close]
  B -->|Hủy đơn hàng| C{Still PENDING_PAYMENT live hold or CONFIRMED?}
  C -- yes --> D[State 10: who, when, reason, refund or no payment]
  C -- no --> E[Refusal message, page re-reads order]
```

### UC-7 — Mock-only tools and state gallery (reviewers/testers)
- **Actor:** Reviewer/tester · **Preconditions:** dev server (or any non-production build) with the mock adapter · **Trigger:** opens an order page, or `/dev/trang-thai-don-hang`.
- **Main flow:** 1. Order pages and the gateway page carry a collapsed panel "Công cụ mô phỏng (chỉ dùng khi thử nghiệm)": "Tua nhanh 15 phút", "Gửi giao dịch thành công đến muộn" (offered only on an expired Mock Payment order), staff transitions (UC-5), "Xác nhận đã thu tiền COD" (COD, pending, shipped or completed), refunds. 2. The gallery renders all ten states, each for COD and Mock Payment where both exist, from deterministic fixtures (`src/lib/mock/order-fixtures.ts`, fixed clock).
- **Alternative / error flows:** with `NEXT_PUBLIC_API_ADAPTER=real` the panel renders nothing. In a production build the panel renders nothing and `/dev/trang-thai-don-hang` answers 404 with no gallery text (`notFound()`); the gateway route stays available.
- **Postconditions:** none beyond the simulated actions.
- **Business rules:** tools exist only for the mock adapter and never in production (`simulationToolsEnabled()`, `devToolsEnabled()`).

```mermaid
flowchart TD
  A{NODE_ENV and adapter} -->|development, mock| B[Panel + gallery available]
  A -->|production build| C[Panel hidden, gallery 404]
  A -->|adapter real| D[Panel hidden]
```

## Lifecycle
The order status and payment status lifecycles are defined in [0010 use-case.md](../backlog-0010-storefront-phase3b-checkout/use-case.md#lifecycle); this ticket only draws them. Mapping of stored status to screen: `PENDING_INVENTORY` → state 1; `PENDING_PAYMENT` → state 2 (state 3 when the last attempt is `FAILED`); `EXPIRED` → 4; `REJECTED_OUT_OF_STOCK` → 5; `CONFIRMED` → 6; `PROCESSING` → 7; `SHIPPED` → 8; `COMPLETED` → 9; `CANCELLED` → 10. State 1 auto-advances when the check ends (the page re-reads every 0.4 s).

## Assumptions & open questions
- Assumption: the late-payment notice shows on `EXPIRED` orders only; the rejection table lists only shortage lines the engine stored.
- Assumption: `reportPaymentResult` has no ownership check (it stands in for a gateway callback).
- Assumption: the countdown follows the adapter clock (`useAdapterNow`); a real adapter must supply server time.
- Open: the simulation-panel code ships in the production client bundle behind a runtime check (unreachable, not stripped); a build-time split is a candidate for the deployment phase.
- Open: `NEXT_PUBLIC_API_ADAPTER` (`mock` by default) is documented in `.env.example`.

## Out of scope
Orders list (0013), order detail layout (0014), tracking screen (0015; `/don-hang/[ma]/theo-doi` was a placeholder when this ticket closed), authentication, backend, a real gateway, "Đặt lại", "Điều chỉnh theo tồn kho" and "Chuyển sang COD" buttons (not in the Owner's action list), review/return/complaint features. The footer link "Đổi trả và hoàn tiền" is covered by 0016.

## Related
- API design: N/A — consumes [docs/backlog-0010-storefront-phase3b-checkout/api-design-app.md](../backlog-0010-storefront-phase3b-checkout/api-design-app.md)
- Use cases 0010: [use-case.md](../backlog-0010-storefront-phase3b-checkout/use-case.md) · Test cases: [test-cases.md](test-cases.md)
- Tests: `src/features/order/orderStateViewModel.test.ts`, `OrderFlows.test.tsx`, `OrderView.test.tsx`, `SimulationPanel.test.tsx`, `StateGallery.test.tsx`, `src/features/payment/GatewayPage.test.tsx`, `src/app/dev/trang-thai-don-hang/page.test.tsx`, `src/lib/api/adapterMode.test.ts` (under `projects/shopsphere/frontend`)
- Follow-up: [bug 0001](../../bugs/0001-cart-emptied-when-order-rejected.md)
