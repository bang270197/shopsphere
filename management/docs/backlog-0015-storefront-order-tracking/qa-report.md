# QA report — backlog 0015 storefront order tracking

**Ticket:** [backlog/0015-storefront-order-tracking.md](../../backlog/0015-storefront-order-tracking.md) · **Date:** 2026-12-20
**Verdict:** PASS
**Environment:** local dev server `npm run dev` at http://localhost:3000 (already running, not restarted), mock adapter (`localStorage` `shopsphere.mock-db`); Playwright 1.x with headless Chromium, desktop 1366×900 and mobile 390×844; a fresh browser context per scenario (clean `localStorage`, seed written once). Demo account `minhanh@example.vn` / `matkhau123`; new users `qa+…@example.vn`. Black-box: no product code read or changed. A second QA agent tested bugs 0004/0005/0006 on the same server in other contexts.

**Counts:** 25 passed / 0 failed / 0 blocked (25 BA test cases) · QA-NN extras listed separately.

## Results — BA test cases

| ID | Priority | Status | Evidence | Notes |
|---|---|---|---|---|
| TC-01 | P0 | PASS | `TC-01-desktop.png` | Processing order stepper — 7 checks ok |
| TC-02 | P0 | PASS | `TC-02.png` | Stepper a11y — 3 checks ok |
| TC-03 | P0 | PASS | `TC-03-completed.png` `TC-03-shipped.png` | Shipped and completed — 6 checks ok |
| TC-04 | P0 | PASS | `TC-04-confirmed.png` `TC-04-pending.png` | No stages before processing — 12 checks ok |
| TC-05 | P0 | PASS | `TC-05-card.png` | Shipping card with data — 4 checks ok |
| TC-06 | P0 | PASS | `TC-06.png` | Shipping card without data — 2 checks ok |
| TC-07 | P1 | PASS | `TC-07.png` | Handover with empty form — 3 checks ok |
| TC-08 | P1 | PASS | `TC-08.png` | Handover with values — 1 checks ok |
| TC-09 | P0 | PASS | `TC-09-desktop.png` | Staff cancel while processing — 7 checks ok |
| TC-10 | P0 | PASS | `TC-10-live.png` `TC-10-seed.png` | Customer cancelled before processing — 5 checks ok |
| TC-11 | P0 | PASS | `TC-11.png` | Expired — 6 checks ok |
| TC-12 | P0 | PASS | `TC-12.png` | Pending payment — 3 checks ok |
| TC-13 | P0 | PASS | `TC-13.png` | After failed attempt — 5 checks ok |
| TC-14 | P0 | PASS | `TC-14-after.png` | Hold lapses while page open — 4 checks ok |
| TC-15 | P0 | PASS | `TC-15-confirmed.png` `TC-15-shipped.png` | COD separate cards — 4 checks ok |
| TC-16 | P0 | PASS | `TC-16-collected.png` `TC-16-completed-unpaid.png` | COD completion vs collection — 5 checks ok |
| TC-17 | P0 | PASS | `TC-17-unpaid-processing.png` | Delivery not derived from payment — 4 checks ok |
| TC-18 | P1 | PASS | `TC-18-after.png` `TC-18-before.png` | Live refresh — 4 checks ok |
| TC-19 | P0 | PASS | `TC-19-pending-inventory.png` `TC-19-rejected.png` | Pre-processing statuses redirect — 2 checks ok |
| TC-20 | P0 | PASS | `TC-20.png` | Signed out — 2 checks ok |
| TC-21 | P0 | PASS | `TC-21-made-up.png` `TC-21-other-user.png` | Other user / unknown — 5 checks ok |
| TC-22 | P0 | PASS | `TC-22-last.png` | Text scan — 39 checks ok |
| TC-23 | P1 | PASS | `TC-23-SS202612080001-1366.png` `TC-23-SS202612080001-390.png` `TC-23-SS202612110001-1366.png` (+1 more in qa-evidence/) | Layout desktop/mobile — 10 checks ok |
| TC-24 | P1 | PASS | `TC-24.png` | Reduced motion — 3 checks ok |
| TC-25 | P1 | PASS | — | Only pay action — 4 checks ok |

## QA-NN — extra cases (reported separately; do not change the verdict)

| ID | Status | Evidence / what | Notes |
|---|---|---|---|
| QA-01 | PASS | "Sao chép" copies exactly `GHN261204118` to the clipboard and shows "Đã sao chép" (TC-05 run) | UC-2 |
| QA-02 | PASS | Customer cancels a fresh confirmed order from the detail page → tracking shows no stepper and "Bạn đã hủy đơn hàng" (TC-10 live variant) | UC-3 |
| QA-03 | PASS | Announcer text on live change: "Đơn hàng đã chuyển sang bước: Đang giao hàng." | UC-6 / TC-18 |

## FAIL details

None.

## Doc drift / caveats (not failures)

- TC-24: no running CSS animation was found in any of the checked states, even without `prefers-reduced-motion`; the spinner icon (only in a pending-check state) was not caught animating. The case is PASS because nothing animates under `reduce`; the "spinner respects motion-reduce" half is unverified.
- TC-03: "each stage has the right short description (texts in the ticket)" was checked against the four descriptions in the use case / seed rendering.
- Seed estimated-date oddity (estimate earlier than order date) as in 0014 QA-03; the tracking page shows it "as entered".

## Not verified

- Real hold expiry (simulated with "Tua nhanh").
- Screen-reader announcement itself (only the `aria-live` region content was asserted).
- Safari/Firefox.

## Observed checks per case (what the script asserted and saw)

### TC-01 — Processing order stepper — PASS
- ok: h1 with code
- ok: header links
- ok: two separate status cards
- ok: 4 stages
- ok: stage 1 completed with time 16/12/2026 19:18
- ok: stage 2 current "Đang diễn ra"
- ok: stages 3-4 "Chưa diễn ra" with "—"

### TC-02 — Stepper a11y — PASS
- ok: ordered list of li
- ok: single aria-current="step" on current: Đang chuẩn bị hàng
- ok: icon + state text on every step (not colour only)

### TC-03 — Shipped and completed — PASS
- ok: shipped: stage 3 current with time
- ok: stage 4 upcoming, no time
- ok: stages 1-2 done
- ok: completed: all 4 done with history times
- ok: no aria-current when all done (or none required)
- ok: stage descriptions match ticket texts

### TC-04 — No stages before processing — PASS
- ok: SS202612190001: no stepper
- ok: SS202612190001: no delivery stage text at all
- ok: SS202612190001: history list present
- ok: SS202612190001: state banner (confirmed)
- ok: SS202612180001: no stepper
- ok: SS202612180001: no delivery stage text at all
- ok: SS202612180001: history list present
- ok: SS202612180001: state banner (confirmed)
- ok: SS202612200001: no stepper
- ok: SS202612200001: no delivery stage text at all
- ok: SS202612200001: history list present
- ok: SS202612200001: state banner (payment-failed)

### TC-05 — Shipping card with data — PASS
- ok: carrier / code / estimated date as entered
- ok: "Sao chép" button
- ok: no external carrier link ()
- ok: copy writes tracking code (GHN261204118)
- copy feedback: |Đã sao chép|

### TC-06 — Shipping card without data — PASS
- ok: exact empty text
- ok: no carrier/code/date/copy anywhere on page

### TC-07 — Handover with empty form — PASS
- ok: shipped (SS202612200003)
- ok: empty-state text
- ok: nothing generated

### TC-08 — Handover with values — PASS
- ok: exactly the entered values

### TC-09 — Staff cancel while processing — PASS
- ok: cancelled (SS202612200003)
- steps: ["done:Đơn hàng đã được xác nhận | Đã hoàn thàn","done:Đang chuẩn bị hàng | Đã hoàn thành | 20/","terminal:Đã hủy | Đã kết thúc | 20/12/2026 22:16 "]
- ok: reached stages shown completed
- ok: terminal "Đã hủy" node with time
- ok: no upcoming steps drawn
- ok: "Cửa hàng đã hủy đơn hàng"
- ok: reason shown
- ok: no delivery-success stage

### TC-10 — Customer cancelled before processing — PASS
- ok: no stepper
- ok: banner "Đơn hàng đã hủy" + "Bạn đã hủy đơn hàng"
- ok: history ends with terminal "Đã hủy" entry
- ok: refund info in payment card
- ok: live cancel by customer: no stepper, "Bạn đã hủy đơn hàng" (SS202612200003)

### TC-11 — Expired — PASS
- ok: no stepper
- ok: banner
- ok: reason text
- ok: cannot pay again text
- ok: "Đã hết hạn" + time last in history: Đã hết hạn / 26/09/2026 17:37
- ok: no pay button

### TC-12 — Pending payment — PASS
- ok: countdown mm:ss (SS202612200003)
- ok: "Thanh toán ngay"
- ok: links to gateway

### TC-13 — After failed attempt — PASS
- ok: banner "Thanh toán không thành công"
- ok: countdown
- ok: "Thanh toán lại"
- ok: not "Thanh toán ngay"
- ok: last-attempt note

### TC-14 — Hold lapses while page open — PASS
- ok: pay button before
- ok: flipped to expired by itself
- ok: pay button gone
- ok: countdown gone

### TC-15 — COD separate cards — PASS
- ok: SS202612190001: order card Đã xác nhận
- ok: SS202612190001: payment card Chờ thanh toán + COD
- ok: SS202612110001: order card Đang giao hàng
- ok: SS202612110001: payment card Chờ thanh toán + COD

### TC-16 — COD completion vs collection — PASS
- ok: order completed (SS202612200003)
- ok: payment still "Chờ thanh toán" after completion
- ok: collect-COD control available
- ok: payment successful only after collection
- ok: collection timestamp text

### TC-17 — Delivery not derived from payment — PASS
- ok: paid + confirmed
- ok: paid+confirmed shows no delivery progress
- ok: unpaid COD processing still shows progress
- ok: …with stage 2 current

### TC-18 — Live refresh — PASS
- ok: processing, stage 2 current (SS202612200003)
- ok: announcer aria-live=polite
- ok: stage 3 became current without manual reload
- ok: announcer text: "Đơn hàng đã chuyển sang bước: Đang giao hàng."

### TC-19 — Pre-processing statuses redirect — PASS
- ok: SS202612200002 (pending-inventory) -> http://localhost:3000/don-hang/SS202612200002
- ok: SS202609110001 (rejected) -> http://localhost:3000/don-hang/SS202609110001

### TC-20 — Signed out — PASS
- ok: next keeps ?from: /don-hang/SS202612160001/theo-doi?from=tab%3Dda-xac-nhan
- ok: returns to tracking with from: http://localhost:3000/don-hang/SS202612160001/theo-doi?from=tab%3Dda-xac-nhan

### TC-21 — Other user / unknown — PASS
- ok: SS202612160001 -> not-found
- ok: no leak
- ok: SS202699999999 -> not-found
- ok: no leak
- ok: identical pages (no existence hint)

### TC-22 — Text scan — PASS
- ok: SS202612200001 no raw enum
- ok: SS202612200001 no review/return/complaint
- ok: SS202612200001 no map/GPS
- ok: SS202612190001 no raw enum
- ok: SS202612190001 no review/return/complaint
- ok: SS202612190001 no map/GPS
- ok: SS202612180001 no raw enum
- ok: SS202612180001 no review/return/complaint
- ok: SS202612180001 no map/GPS
- ok: SS202612160001 no raw enum
- ok: SS202612160001 no review/return/complaint
- ok: SS202612160001 no map/GPS
- ok: SS202612140001 no raw enum
- ok: SS202612140001 no review/return/complaint
- ok: SS202612140001 no map/GPS
- ok: SS202612110001 no raw enum
- ok: SS202612110001 no review/return/complaint
- ok: SS202612110001 no map/GPS
- ok: SS202612080001 no raw enum
- ok: SS202612080001 no review/return/complaint
- ok: SS202612080001 no map/GPS
- ok: SS202611300001 no raw enum
- ok: SS202611300001 no review/return/complaint
- ok: SS202611300001 no map/GPS
- ok: SS202611150001 no raw enum
- ok: SS202611150001 no review/return/complaint
- ok: SS202611150001 no map/GPS
- ok: SS202610310001 no raw enum
- ok: SS202610310001 no review/return/complaint
- ok: SS202610310001 no map/GPS
- ok: SS202610110001 no raw enum
- ok: SS202610110001 no review/return/complaint
- ok: SS202610110001 no map/GPS
- ok: SS202609260001 no raw enum
- ok: SS202609260001 no review/return/complaint
- ok: SS202609260001 no map/GPS
- ok: SS202608240001 no raw enum
- ok: SS202608240001 no review/return/complaint
- ok: SS202608240001 no map/GPS

### TC-23 — Layout desktop/mobile — PASS
- ok: SS202612080001@1366 no overflow (0)
- ok: horizontal stepper (same row) [{"l":95,"t":608},{"l":392,"t":608},{"l":689,"t":608},{"l":986,"t":608}]
- ok: text under each step
- ok: SS202612110001@1366 no overflow (0)
- ok: horizontal stepper (same row) [{"l":95,"t":608},{"l":392,"t":608},{"l":689,"t":608},{"l":986,"t":608}]
- ok: text under each step
- ok: SS202612080001@390 no overflow (0)
- ok: vertical timeline [{"l":28,"t":897},{"l":28,"t":1039},{"l":28,"t":1161},{"l":28,"t":1303}]
- ok: SS202612110001@390 no overflow (0)
- ok: vertical timeline [{"l":28,"t":897},{"l":28,"t":1039},{"l":28,"t":1161},{"l":28,"t":1303}]

### TC-24 — Reduced motion — PASS
- ok: SS202612160001 reduce: running animations []
- ok: SS202612110001 reduce: running animations []
- ok: SS202612200001 reduce: running animations []
- counts: SS202612160001 0, SS202612110001 0, SS202612200001 0
- no-preference running animations (reference): 0

### TC-25 — Only pay action — PASS
- ok: SS202612190001: no cancel (Đơn hàng của tôi | SS202612190001 | Xem chi tiết đơn hàng | ← Quay lại danh sách)
- ok: SS202612200001: no cancel (SS202612200001 | Xem chi tiết đơn hàng | ← Quay lại danh sách | Thanh toán lại)
- ok: pay action offered
- ok: SS202612160001: no cancel (Đơn hàng của tôi | SS202612160001 | Xem chi tiết đơn hàng | ← Quay lại danh sách)

## Evidence & method

Screenshots in `qa-evidence/` are named by case ID. No trace archives were kept (no failure needed one). Test scripts lived in a scratch directory outside the repository and were deleted. Redaction: no tokens/credentials are recorded; the only account is the documented demo user.
