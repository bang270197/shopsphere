# Test cases — Storefront: order tracking screen

**Ticket:** [backlog/0015-storefront-order-tracking.md](../../backlog/0015-storefront-order-tracking.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
`/don-hang/[ma]/theo-doi`: four-stage progress, status cards, shipping card, terminal states, banners, freshness. Seeded orders in all statuses and live simulation. Browser, dev server, 1366 and 390.

## Use cases (IDs the use-case doc must follow)
- UC-1 Follow delivery progress (confirmed → processing → shipped → completed) · UC-2 See shipping information (only if staff entered it) · UC-3 Cancelled or expired order · UC-4 Pending-payment / failed-payment order (hold, pay again) · UC-5 COD order with payment separate · UC-6 Live refresh · UC-7 Access control and redirects

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 | Order `Đang xử lý` | 1. Open tracking | Header (code, "Xem chi tiết đơn hàng", "Quay lại danh sách"); two separate status cards; stepper with 4 stages; stage 1 "Đơn hàng đã được xác nhận" completed with time from history, stage 2 "Đang chuẩn bị hàng" (state text "Đang diễn ra"), stages 3–4 "Chưa diễn ra" with "—" for time |
| TC-02 | P0 | UC-1 | As TC-01 | 1. Check the stepper accessibility | Ordered-list semantics, `aria-current="step"` on the current step, state by icon + text ("Đã hoàn thành"/"Đang diễn ra"/"Chưa diễn ra"), not colour only |
| TC-03 | P0 | UC-1 | `Đang giao hàng` and `Đã hoàn thành` orders | 1. Open each | Stage 3 current; stage 4 completed when completed; each stage has the right short description (texts in the ticket) and time only from history |
| TC-04 | P0 | UC-1 | Order `Đã xác nhận` or `Chờ thanh toán`, never processed | 1. Open tracking | NO delivery stages (not even "chưa diễn ra"); matching state banner plus plain "Lịch sử cập nhật" list |
| TC-05 | P0 | UC-2 | Shipped order WITH staff data | 1. Check shipping card | Carrier, tracking code with "Sao chép", estimated date; no tracking link to a carrier site |
| TC-06 | P0 | UC-2 | Shipped order WITHOUT data | 1. Check shipping card | Only "Chưa có thông tin vận chuyển. Chúng tôi sẽ cập nhật ngay khi đơn vị vận chuyển tiếp nhận."; no invented carrier, code, or date anywhere |
| TC-07 | P1 | UC-2 | Handover via panel with empty form | 1. Move to shipped | Nothing is generated |
| TC-08 | P1 | UC-2 | Handover via panel with carrier, code, date | 1. Open tracking | Exactly the entered values appear |
| TC-09 | P0 | UC-3 | Order cancelled by staff while processing (panel) | 1. Open tracking | Reached steps shown as completed + one terminal "Đã hủy" node with time, "Cửa hàng đã hủy đơn hàng" and reason if recorded; no upcoming steps drawn |
| TC-10 | P0 | UC-3 | Order cancelled by the customer before processing | 1. Open tracking | No stepper; banner "Đơn hàng đã hủy" with "Bạn đã hủy đơn hàng"; history list ends with the terminal entry; refund info in payment card if paid |
| TC-11 | P0 | UC-3 | Expired order | 1. Open tracking | Never processed, so no stepper: banner "Đơn hàng đã hết hạn" with "Lý do: Hết thời gian giữ hàng mà chưa thanh toán." and "Đơn hàng không còn hiệu lực nên không thể thanh toán lại."; "Đã hết hạn" with its time as the last entry of "Lịch sử cập nhật"; no pay button |
| TC-12 | P0 | UC-4 | Mock order `Chờ thanh toán`, hold valid | 1. Open tracking | Countdown; "Thanh toán ngay" button |
| TC-13 | P0 | UC-4 | After a failed attempt, hold valid | 1. Open tracking | State banner "Thanh toán không thành công", countdown, "Thanh toán lại" button |
| TC-14 | P0 | UC-4 | Same order; fast-forward past the hold with the page open | 1. Wait/fast-forward | Page flips by itself to the expired view; pay button disappears |
| TC-15 | P0 | UC-5 | COD `Đã xác nhận` and `Đang giao` | 1. Open tracking | Order status and payment status in separate cards; payment "Chờ thanh toán" with "Thanh toán khi nhận hàng" |
| TC-16 | P0 | UC-5 | COD shipped → completed via panel | 1. Complete the order 2. Then "Xác nhận đã thu tiền COD" | After completion payment still "Chờ thanh toán"; becomes successful only after collection is recorded |
| TC-17 | P0 | UC-5 | Any | 1. Compare payment vs delivery state | Delivery state is never derived from payment status (paid + confirmed shows no delivery progress) |
| TC-18 | P1 | UC-6 | Tracking open; advance the order in the panel/other tab | 1. Wait a few seconds / refocus tab | Stage updates without manual reload; `aria-live="polite"` announces the change |
| TC-19 | P0 | UC-7 | Orders `Đang kiểm tra tồn kho` and `Bị từ chối do hết hàng` | 1. Open their tracking URL | Redirect to the detail page |
| TC-20 | P0 | UC-7 | Signed out | 1. Open a tracking URL | Redirect to `/dang-nhap?next=…` (keeps `?from=`) |
| TC-21 | P0 | UC-7 | Another user's order / unknown code | 1. Open its tracking URL | Not-found page |
| TC-22 | P0 | UC-1..5 | All seeded statuses | 1. Scan text | No raw enum codes; no review/return/complaint features; no map or GPS |
| TC-23 | P1 | UC-1 | 1366 and 390 | 1. View a shipped order | Desktop horizontal stepper with text under steps; mobile vertical timeline; no overflow |
| TC-24 | P1 | UC-1 | `prefers-reduced-motion` | 1. Open tracking | No required animation (only the spinner icon animates and respects `motion-reduce`) |
| TC-25 | P1 | UC-5 | Tracking page | 1. Look for cancel | Only the pay action is offered here; cancel stays on the detail page |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Demo user and 15 seeded orders; one seeded `SHIPPED` order has staff data and at least one has none. Cancelled-after-processing and expiry are produced live via the "Công cụ mô phỏng" panel (dev server). A second user for TC-21.

## Out of scope
Reviews, returns/exchanges, complaints, GPS/map, carrier API, push notifications, estimated delivery computation.
