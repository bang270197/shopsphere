# QA report — backlog 0014 storefront order detail

**Ticket:** [backlog/0014-storefront-order-detail.md](../../backlog/0014-storefront-order-detail.md) · **Date:** 2026-12-20
**Verdict:** PASS
**Environment:** local dev server `npm run dev` at http://localhost:3000 (already running, not restarted), mock adapter (`localStorage` `shopsphere.mock-db`); Playwright 1.x with headless Chromium, desktop 1366×900 and mobile 390×844; a fresh browser context per scenario (clean `localStorage`, seed written once). Demo account `minhanh@example.vn` / `matkhau123`; new users `qa+…@example.vn`. Black-box: no product code read or changed. A second QA agent tested bugs 0004/0005/0006 on the same server in other contexts.

**Counts:** 25 passed / 0 failed / 0 blocked (25 BA test cases) · QA-NN extras listed separately.

## Results — BA test cases

| ID | Priority | Status | Evidence | Notes |
|---|---|---|---|---|
| TC-01 | P0 | PASS | `TC-01-desktop.png` | Header + five groups — 8 checks ok |
| TC-02 | P0 | PASS | `TC-02-products.png` | Product lines — 8 checks ok |
| TC-03 | P0 | PASS | `TC-03-payment-fee.png` `TC-03-payment.png` | Payment group — 9 checks ok |
| TC-04 | P0 | PASS | `TC-04-after-changes.png` `TC-04-catalog-new-price.png` | Snapshot — 4 checks ok |
| TC-05 | P1 | PASS | `TC-05-hidden-product.png` `TC-05-tamper-rejected.png` | Missing product plain text — 1 checks ok |
| TC-06 | P0 | PASS | `TC-06-delivery.png` | Delivery group (confirmed) — 4 checks ok |
| TC-07 | P0 | PASS | `TC-07-with-data.png` | Shipped with data — 3 checks ok |
| TC-08 | P0 | PASS | `TC-08-without-data.png` | Shipped without data — 2 checks ok |
| TC-09 | P0 | PASS | `TC-09-after.png` `TC-09-dialog.png` | Cancel COD confirmed — 8 checks ok |
| TC-10 | P0 | PASS | `TC-10-dialog.png` `TC-10-refund.png` | Cancel paid -> refund — 7 checks ok |
| TC-11 | P0 | PASS | `TC-11-last.png` | No cancel from processing on — 6 checks ok |
| TC-12 | P1 | PASS | `TC-12-refused.png` | Cancel race — 4 checks ok |
| TC-13 | P0 | PASS | `TC-13-actions.png` `TC-13-gateway.png` | Pay now (no attempt) — 9 checks ok |
| TC-14 | P0 | PASS | `TC-14-after-real-failure.png` `TC-14-seed.png` | Pay again after failure — 4 checks ok |
| TC-15 | P0 | PASS | `TC-15-after.png` `TC-15-before.png` | Expire by fast-forward — 5 checks ok |
| TC-16 | P1 | PASS | `TC-16-cod.png` | COD order no pay — 4 checks ok |
| TC-17 | P0 | PASS | `TC-17.png` | Navigate track/back — 4 checks ok |
| TC-18 | P0 | PASS | `TC-18-redirect.png` | Signed out — 3 checks ok |
| TC-19 | P0 | PASS | `TC-19-made-up.png` `TC-19-other-user.png` | Access control — 5 checks ok |
| TC-20 | P0 | PASS | `TC-20-ledger.png` | Partial refund ledger — 5 checks ok |
| TC-21 | P1 | PASS | `TC-21-no-records.png` | Refunded without records — 2 checks ok |
| TC-22 | P0 | PASS | `TC-22-expired.png` `TC-22-pending-inventory.png` `TC-22-rejected.png` | Special states — 13 checks ok |
| TC-23 | P0 | PASS | `TC-23-last.png` | No raw enums, no review/return — 30 checks ok |
| TC-24 | P1 | PASS | `TC-24-SS202612110001-1366.png` `TC-24-SS202612110001-390.png` `TC-24-SS202612190001-1366.png` (+1 more in qa-evidence/) | Layout — 8 checks ok |
| TC-25 | P2 | PASS | `TC-25-dialog.png` | Landmarks/keyboard — 4 checks ok |

## QA-NN — extra cases (reported separately; do not change the verdict)

| ID | Status | Evidence / what | Notes |
|---|---|---|---|
| QA-01 | PASS | Order with carrier + tracking code but no estimated date omits the date row (SS202611150001) | UC-2 "only as entered" |
| QA-02 | PASS | TC-12: the cancel dialog stays open after another tab moved the order; confirming shows the refusal and the page re-reads to "Đang xử lý" | Also listed under TC-12 |
| QA-03 | NOTE | Seed data: "Dự kiến giao" dates precede the order date (SS202612110001 placed 11/12, estimated 06/12; SS202611300001 placed 30/11, estimated 25/11; SS202608240001 placed 24/08, estimated 20/08) | Display is correct ("as entered"); the seed values are illogical — cosmetic, suggest fixing the seed |

## FAIL details

None.

## Doc drift / caveats (not failures)

- TC-05: no UI path removes a product from the catalogue (admin can only hide it), and tampering with the stored order trips the integrity seal ("Không thể tải đơn hàng"). Verified instead by hiding product p008 in admin: the order line turns into plain text while the other line stays a link. Reported PASS with this caveat.
- TC-21: no UI path produces a REFUNDED payment without refund records; verified by clearing `refunds` of a seeded order in the test browser's own `localStorage` (the integrity seal does not cover `refunds`), then reloading.
- TC-14: "after one failed attempt" verified on the seeded order SS…200001 (failed attempt already recorded) and the gateway offers a failure action; both show "Thanh toán lại".
- TC-11/TC-16 "Hủy" buttons inside the dev "Công cụ mô phỏng" panel (staff cancel) are ignored — only the customer actions are asserted.

## Not verified

- Print styles (out of scope).
- Hidden product still opened at its direct product URL right after hiding (observed once, not investigated; belongs to the catalogue tickets, not 0014).
- Real 15-minute hold expiry (simulated by "Tua nhanh 15 phút").

## Observed checks per case (what the script asserted and saw)

### TC-01 — Header + five groups — PASS
- ok: h1 = "Đơn hàng <mã>"
- ok: group heading Thông tin chung
- ok: group heading Sản phẩm trong đơn
- ok: group heading Thông tin giao hàng
- ok: group heading Thông tin thanh toán
- ok: group heading Thao tác
- ok: code + date
- ok: two labelled badges

### TC-02 — Product lines — PASS
- ok: thumbnails
- ok: name
- ok: variant options
- ok: variant SKU (not product SKU)
- ok: plain SKU for non-variant line
- ok: unit price × qty = line total
- ok: list price struck-through: Giá gốc 199.000₫ / Giá gốc 389.000₫
- ok: single line sale (1.390.000 / 1.890.000)

### TC-03 — Payment group — PASS
- ok: method + status
- ok: Tổng tiền hàng
- ok: free shipping label
- ok: total
- ok: no discount line when 0
- ok: COD pending note
- ok: grand total emphasised (weight/size 500/14px,700/30px)
- ok: another order: subtotal
- ok: fee order: 449.000 + 30.000 = 479.000 (SS202612200003)

### TC-04 — Snapshot — PASS
- ok: catalog now shows new price 399.000₫
- ok: products/delivery/payment text unchanged
- ok: unit price still 449.000₫
- ok: address snapshot unchanged

### TC-05 — Missing product plain text — PASS
- ok: existing product -> link to live page
- BLOCKED: tampering with stored order is rejected by integrity seal ("Không thể tải đơn hàng"); no admin delete exists to remove a product
- before hide: laptop line links=1
- after hiding p008 via admin: product links=["/san-pham/vay-midi-hoa-nhi-lavie"]
- hidden product page: still visible
- PASS (via hide): hidden product shown as plain text, other line still linked; direct DB tamper blocked by integrity seal

### TC-06 — Delivery group (confirmed) — PASS
- ok: recipient/phone/address
- ok: method
- ok: pre-shipment note
- ok: no invented carrier rows

### TC-07 — Shipped with data — PASS
- ok: carrier / code / date exactly as seeded
- ok: no "chưa cập nhật" text
- ok: order with carrier+code but no date: date row omitted

### TC-08 — Shipped without data — PASS
- ok: exact text
- ok: no carrier/code/date rows

### TC-09 — Cancel COD confirmed — PASS
- ok: confirmation dialog explains effect: Hủy đơn hàng này? | Đơn hàng SS202612190001 sẽ bị hủy và hàng đang giữ cho bạn được nhả về kho. | Lý do hủy (không bắt buộc) | Đổi ý | Đặt nhầm sản phẩm | Tìm được giá tốt hơn | Lý do khác | Giữ đơn hàng | Hủy đơn hàng
- ok: reasons offered (4)
- ok: toast "Đã hủy đơn hàng"
- ok: status Đã hủy
- ok: who/when
- ok: reason
- ok: "Không phát sinh thanh toán"
- ok: cancel button gone

### TC-10 — Cancel paid -> refund — PASS
- ok: dialog mentions refund
- ok: toast incl. refund amount
- ok: payment status Đã hoàn tiền
- ok: refund block
- ok: refund amount + date
- ok: total refunded 1.390.000₫ / remaining 0₫
- ok: reason text present

### TC-11 — No cancel from processing on — PASS
- ok: SS202612160001 has no customer cancel control in DOM (count 0)
- ok: SS202612140001 has no customer cancel control in DOM (count 0)
- ok: SS202612110001 has no customer cancel control in DOM (count 0)
- ok: SS202612080001 has no customer cancel control in DOM (count 0)
- ok: SS202611300001 has no customer cancel control in DOM (count 0)
- ok: SS202611150001 has no customer cancel control in DOM (count 0)

### TC-12 — Cancel race — PASS
- ok: order confirmed (SS202612200003)
- dialog still open after other tab moved order: 1
- ok: refusal message shown
- ok: page refreshed to Đang xử lý
- ok: cancel button gone

### TC-13 — Pay now (no attempt) — PASS
- ok: PENDING_PAYMENT (SS202612200003)
- ok: "Thanh toán ngay"
- ok: links to gateway
- ok: cancel present
- ok: track present
- ok: back present
- ok: countdown present
- ok: no switch-to-COD
- ok: gateway opens: http://localhost:3000/thanh-toan/cong-thanh-toan/SS202612200003

### TC-14 — Pay again after failure — PASS
- ok: seed with failed attempt shows "Thanh toán lại"
- ok: not "Thanh toán ngay"
- ok: failed banner
- gateway buttons: Thanh toán thành công | Thanh toán thất bại | Hủy và quay lại
- ok: after a real failed attempt: "Thanh toán lại"

### TC-15 — Expire by fast-forward — PASS
- ok: countdown visible
- ok: flipped to Đã hết hạn without manual reload
- ok: no pay button
- ok: no cancel button
- ok: countdown gone

### TC-16 — COD order no pay — PASS
- ok: SS202612190001: no pay button
- ok: SS202612190001: no switch-to-COD
- ok: SS202612200002: no pay button
- ok: SS202612200002: no switch-to-COD

### TC-17 — Navigate track/back — PASS
- ok: tracking opens: http://localhost:3000/don-hang/SS202612190001/theo-doi?from=tab%3Dda-xac-nhan
- ok: back keeps filters: http://localhost:3000/don-hang?tab=da-xac-nhan
- ok: list filtered (2)
- ok: no track link for rejected order

### TC-18 — Signed out — PASS
- ok: SS202612190001 next=/don-hang/SS202612190001 (from dropped)
- ok: SS202610310001 next=/don-hang/SS202610310001 (from dropped)
- ok: returns to detail after sign-in

### TC-19 — Access control — PASS
- ok: SS202612190001 -> not-found
- ok: no data leaked
- ok: SS202699999999 -> not-found
- ok: no data leaked
- ok: identical page for existing-other and made-up (no existence hint)

### TC-20 — Partial refund ledger — PASS
- ok: payment status partial
- ok: refund block
- ok: ledger row: reason/date/amount
- ok: total refunded 100.000₫
- ok: remaining 11.729.000₫ (11.829.000 − 100.000)

### TC-21 — Refunded without records — PASS
- ok: "Chưa có khoản hoàn tiền nào được ghi nhận."
- ok: no invented amounts

### TC-22 — Special states — PASS
- ok: rejected banner
- ok: per-line table header
- ok: requested vs available per line (3/1, 1/0)
- ok: no delivery progress
- ok: only back-to-cart + back-to-list
- ok: no cancel/pay
- ok: expired banner
- ok: no delivery progress
- ok: no pay/cancel
- ok: tracking link allowed for expired (per 0013 TC-13)
- ok: pending-inventory banner
- ok: no delivery progress
- ok: no pay/cancel/track while PENDING_INVENTORY (links: Trang chủ | Đơn hàng của tôi | Sạc nhanh Voltix 65W GaN 2 cổng | ← Quay lại danh sách đơn hàng)

### TC-23 — No raw enums, no review/return — PASS
- ok: SS202612200002 no raw enum
- ok: SS202612200002 no review/return/complaint
- ok: SS202612200001 no raw enum
- ok: SS202612200001 no review/return/complaint
- ok: SS202612190001 no raw enum
- ok: SS202612190001 no review/return/complaint
- ok: SS202612180001 no raw enum
- ok: SS202612180001 no review/return/complaint
- ok: SS202612160001 no raw enum
- ok: SS202612160001 no review/return/complaint
- ok: SS202612140001 no raw enum
- ok: SS202612140001 no review/return/complaint
- ok: SS202612110001 no raw enum
- ok: SS202612110001 no review/return/complaint
- ok: SS202612080001 no raw enum
- ok: SS202612080001 no review/return/complaint
- ok: SS202611300001 no raw enum
- ok: SS202611300001 no review/return/complaint
- ok: SS202611150001 no raw enum
- ok: SS202611150001 no review/return/complaint
- ok: SS202610310001 no raw enum
- ok: SS202610310001 no review/return/complaint
- ok: SS202610110001 no raw enum
- ok: SS202610110001 no review/return/complaint
- ok: SS202609260001 no raw enum
- ok: SS202609260001 no review/return/complaint
- ok: SS202609110001 no raw enum
- ok: SS202609110001 no review/return/complaint
- ok: SS202608240001 no raw enum
- ok: SS202608240001 no review/return/complaint

### TC-24 — Layout — PASS
- ok: SS202612190001@1366 no overflow (0)
- ok: SS202612190001@1366 two columns, payment column right + sticky {"payLeft":907,"prodLeft":75,"payTop":398,"prodTop":610,"actTop":794.5,"prodBottom":881,"sticky":true}
- ok: SS202612110001@1366 no overflow (0)
- ok: SS202612110001@1366 two columns, payment column right + sticky {"payLeft":907,"prodLeft":75,"payTop":574,"prodTop":786,"actTop":970.5,"prodBottom":1059,"sticky":true}
- ok: SS202612190001@390 no overflow (0)
- ok: SS202612190001@390 single column, actions below products {"payLeft":12,"prodLeft":12,"payTop":1500.296875,"prodTop":711,"actTop":1888.796875,"prodBottom":1039,"sticky":false}
- ok: SS202612110001@390 no overflow (0)
- ok: SS202612110001@390 single column, actions below products {"payLeft":12,"prodLeft":12,"payTop":1904.296875,"prodTop":1027,"actTop":2292.796875,"prodBottom":1339,"sticky":false}

### TC-25 — Landmarks/keyboard — PASS
- ok: all 6 sections labelled: ["Trạng thái hiện tại của đơn hàng","Thông tin chung","Sản phẩm trong đơn","Thông tin giao hàng","Thông tin thanh toán","Thao tác"]
- ok: actions reachable by Tab
- ok: Enter on cancel opens dialog
- ok: Escape closes dialog

## Evidence & method

Screenshots in `qa-evidence/` are named by case ID. No trace archives were kept (no failure needed one). Test scripts lived in a scratch directory outside the repository and were deleted. Redaction: no tokens/credentials are recorded; the only account is the documented demo user.
