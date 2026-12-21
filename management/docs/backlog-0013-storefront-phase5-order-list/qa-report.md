# QA report — backlog 0013 storefront phase5 order list

**Ticket:** [backlog/0013-storefront-phase5-order-list.md](../../backlog/0013-storefront-phase5-order-list.md) · **Date:** 2026-12-20
**Verdict:** PASS
**Environment:** local dev server `npm run dev` at http://localhost:3000 (already running, not restarted), mock adapter (`localStorage` `shopsphere.mock-db`); Playwright 1.x with headless Chromium, desktop 1366×900 and mobile 390×844; a fresh browser context per scenario (clean `localStorage`, seed written once). Demo account `minhanh@example.vn` / `matkhau123`; new users `qa+…@example.vn`. Black-box: no product code read or changed. A second QA agent tested bugs 0004/0005/0006 on the same server in other contexts.

**Counts:** 22 passed / 0 failed / 0 blocked (22 BA test cases) · QA-NN extras listed separately.

## Results — BA test cases

| ID | Priority | Status | Evidence | Notes |
|---|---|---|---|---|
| TC-01 | P0 | PASS | `TC-01-all.png` `TC-01-page1.png` | First 10 newest first — 6 checks ok |
| TC-02 | P0 | PASS | `TC-02-card.png` | Card content — 10 checks ok |
| TC-03 | P0 | PASS | `TC-03-all.png` | No raw enums / Vietnamese — 5 checks ok |
| TC-04 | P0 | PASS | `TC-04-Chờ_thanh_toán.png` `TC-04-Tất_cả.png` `TC-04-Đang_giao_hàng.png` (+4 more in qa-evidence/) | Tabs — 20 checks ok |
| TC-05 | P0 | PASS | `TC-05-filter-Bị_từ_chối_do_hết_hàng.png` `TC-05-filter-Đang_kiểm_tra_tồn_kho.png` `TC-05-filter-Đã_hết_hạn.png` | Tab-less statuses — 7 checks ok |
| TC-06 | P0 | PASS | `TC-06-partial.png` | Search — 9 checks ok |
| TC-07 | P1 | PASS | `TC-07.png` | No match — 4 checks ok |
| TC-08 | P0 | PASS | `TC-08-completed.png` `TC-08-other-tab.png` | Status filter — 11 checks ok |
| TC-09 | P0 | PASS | `TC-09-partial.png` | Payment filter — 5 checks ok |
| TC-10 | P1 | PASS | `TC-10-custom.png` `TC-10-inverted.png` | Date filters — 10 checks ok |
| TC-11 | P1 | PASS | `TC-11-combined.png` | Combine/chips/clear — 5 checks ok |
| TC-12 | P1 | PASS | `TC-12-state.png` | URL state — 5 checks ok |
| TC-13 | P0 | PASS | `TC-13-all.png` | Track button rule — 15 checks ok |
| TC-14 | P0 | PASS | `TC-14-detail.png` | Detail + back keeps filters — 4 checks ok |
| TC-15 | P1 | PASS | `TC-15.png` | Track link — 1 checks ok |
| TC-16 | P0 | PASS | `TC-16.png` | Signed out redirect — 3 checks ok |
| TC-17 | P1 | PASS | `TC-17.png` | Empty state — 4 checks ok |
| TC-18 | P1 | PASS | `TC-18-loading.png` | Loading skeleton — 2 checks ok |
| TC-19 | P1 | PASS | `TC-19-after-check.png` `TC-19.png` | New order first — 5 checks ok |
| TC-20 | P1 | PASS | `TC-20.png` | Other user own orders — 3 checks ok |
| TC-21 | P1 | PASS | `TC-21-filtered.png` `TC-21-list.png` `TC-21-sheet.png` | Mobile 390 — 6 checks ok |
| TC-22 | P2 | PASS | `TC-22.png` | Semantics — 5 checks ok |

## QA-NN — extra cases (reported separately; do not change the verdict)

| ID | Status | Evidence / what | Notes |
|---|---|---|---|
| QA-01 | PASS | Status filter URL slug `tt_don=da-huy` is accepted and filters to the 2 cancelled orders (TC-12 probe) | URL contract |
| QA-02 | PASS | A single date bound is kept in the URL (`?den=` / `?tu=`) while the inverted-range alert `Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.` shows (TC-10-inverted.png) | Only complete when the second bound is entered after the first has been applied |

## FAIL details

None.

## Doc drift / caveats (not failures)

- TC-22 says "tabs with `aria-current`/tablist": the build uses `<nav aria-label="Nhóm đơn hàng">` with links and `aria-current="page"` (no `role=tablist`). Accepted by the case wording (alternative); doc drift only.
- TC-18 is verified through a skeleton (`animate-pulse`) observed under 20x CPU and slow-network throttling; `aria-busy="true"` was not observed.
- Date presets are relative to "now" in the browser (7/30/90 days gave 6/9/13 orders for this seed on 2026-12-20).

## Not verified

- TC-18 uses emulated throttling, not a real slow device.
- Safari/Firefox.
- Paging beyond the 15 seeded orders (second page tested only via "Xem thêm" on the seed).

## Observed checks per case (what the script asserted and saw)

### TC-01 — First 10 newest first — PASS
- ok: 10 cards (10)
- ok: order is newest-first: SS202612200002,SS202612200001,SS202612190001,SS202612180001,SS202612160001,SS202612140001,SS202612110001,SS202612080001,SS202611300001,SS202611150001
- ok: "Đang hiển thị 10 / 15 đơn hàng"
- ok: Xem thêm loads the remaining 5 (all 15 in order)
- ok: "15 / 15"
- ok: placed-at descending

### TC-02 — Card content — PASS
- ok: code as heading
- ok: code monospace (ui-monospace, SFMono-Regular, Menlo, Mon)
- ok: Đặt lúc dd/MM/yyyy HH:mm
- ok: first product × qty + "và N sản phẩm khác"
- ok: thumbnail
- ok: total from snapshot
- ok: payment method label
- ok: two labelled badges
- ok: Xem chi tiết
- ok: single-line order has no "và N khác"

### TC-03 — No raw enums / Vietnamese — PASS
- ok: no raw enum codes 
- ok: SS202610110001 shows "Không phát sinh thanh toán"
- ok: SS202609110001 shows "Không phát sinh thanh toán"
- ok: expired keeps "Thanh toán hết hạn"
- ok: cancelled+refunded shows "Đã hoàn tiền"

### TC-04 — Tabs — PASS
- ok: tab label count Tất cả, 15 đơn hàng
- ok: Tất cả shows 15 cards (expected 15)
- ok: tab label count Chờ thanh toán, 1 đơn hàng
- ok: Chờ thanh toán shows 1 cards (expected 1)
- ok: Chờ thanh toán only that status
- ok: tab label count Đã xác nhận, 2 đơn hàng
- ok: Đã xác nhận shows 2 cards (expected 2)
- ok: Đã xác nhận only that status
- ok: tab label count Đang xử lý, 2 đơn hàng
- ok: Đang xử lý shows 2 cards (expected 2)
- ok: Đang xử lý only that status
- ok: tab label count Đang giao hàng, 2 đơn hàng
- ok: Đang giao hàng shows 2 cards (expected 2)
- ok: Đang giao hàng only that status
- ok: tab label count Đã hoàn thành, 3 đơn hàng
- ok: Đã hoàn thành shows 3 cards (expected 3)
- ok: Đã hoàn thành only that status
- ok: tab label count Đã hủy, 2 đơn hàng
- ok: Đã hủy shows 2 cards (expected 2)
- ok: Đã hủy only that status

### TC-05 — Tab-less statuses — PASS
- ok: SS202612200002 in "Tất cả"
- ok: SS202609260001 in "Tất cả"
- ok: SS202609110001 in "Tất cả"
- ok: status filter Đang kiểm tra tồn kho => SS202612200002
- ok: status filter Đã hết hạn => SS202609260001
- ok: status filter Bị từ chối do hết hàng => SS202609110001
- ok: never inside Đã hủy (SS202610310001,SS202610110001)

### TC-06 — Search — PASS
- ok: search "ss202612190001" => SS202612190001
- ok: URL has ma= (ma=ss202612190001)
- ok: search "SS2026 12190001" => SS202612190001
- ok: URL has ma= (ma=SS2026+12190001)
- ok: search "  SS202612190001  " => SS202612190001
- ok: URL has ma= (ma=SS202612190001)
- ok: search "12190001" => SS202612190001
- ok: URL has ma= (ma=12190001)
- ok: partial 202611 => SS202611300001,SS202611150001

### TC-07 — No match — PASS
- ok: shows what was searched
- ok: Xóa bộ lọc
- ok: no cards
- ok: cleared -> list back

### TC-08 — Status filter — PASS
- ok: dropdown present on Tất cả
- ok: Đang kiểm tra tồn kho => SS202612200002
- ok: Chờ thanh toán => SS202612200001
- ok: Đã xác nhận => SS202612190001,SS202612180001
- ok: Đang xử lý => SS202612160001,SS202612140001
- ok: Đang giao hàng => SS202612110001,SS202612080001
- ok: Đã hoàn thành => SS202611300001,SS202611150001,SS202608240001
- ok: Đã hủy => SS202610310001,SS202610110001
- ok: Đã hết hạn => SS202609260001
- ok: Bị từ chối do hết hàng => SS202609110001
- ok: dropdown absent on other tabs

### TC-09 — Payment filter — PASS
- ok: Chờ thanh toán => SS202612200002,SS202612200001,SS202612190001,SS202612140001,SS202612110001 (expected 5)
- ok: Thanh toán thành công => SS202612180001,SS202612160001,SS202612080001,SS202611300001,SS202608240001 (expected 5)
- ok: Thanh toán hết hạn => SS202609260001 (expected 1)
- ok: Đã hoàn tiền => SS202610310001 (expected 1)
- ok: Đã hoàn tiền một phần => SS202611150001 (expected 1)

### TC-10 — Date filters — PASS
- ok: 7 ngày => 6 (expected 6) SS202612140001
- ok: aria-pressed true
- ok: 30 ngày => 9 (expected 9) SS202611300001
- ok: aria-pressed true
- ok: 90 ngày => 13 (expected 13) SS202609260001
- ok: aria-pressed true
- ok: custom 08..11/12 inclusive => SS202612110001,SS202612080001
- ok: same day 11/12 => SS202612110001
- ok: inverted range shows Vietnamese error: Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.
- ok: not silently dropped

### TC-11 — Combine/chips/clear — PASS
- ok: AND combination => SS202611300001
- ok: count text consistent: Đang hiển thị 1 / 1 đơn hàng
- ok: chips show active filters
- ok: clear resets
- ok: URL reset: 

### TC-12 — URL state — PASS
- ok: slugs in URL: ?ma=2026&tab=da-hoan-thanh&tt_tt=thanh-cong
- ok: reload preserves
- ok: new tab same state (2)
- ok: Back button restores state
- ok: (probe) tt_don slug accepted: SS202610310001,SS202610110001

### TC-13 — Track button rule — PASS
- ok: SS202612200002 track button hidden (should hide)
- ok: SS202612200001 track button shown (should show)
- ok: SS202612190001 track button shown (should show)
- ok: SS202612180001 track button shown (should show)
- ok: SS202612160001 track button shown (should show)
- ok: SS202612140001 track button shown (should show)
- ok: SS202612110001 track button shown (should show)
- ok: SS202612080001 track button shown (should show)
- ok: SS202611300001 track button shown (should show)
- ok: SS202611150001 track button shown (should show)
- ok: SS202610310001 track button shown (should show)
- ok: SS202610110001 track button shown (should show)
- ok: SS202609260001 track button shown (should show)
- ok: SS202609110001 track button hidden (should hide)
- ok: SS202608240001 track button shown (should show)

### TC-14 — Detail + back keeps filters — PASS
- ok: detail url http://localhost:3000/don-hang/SS202610310001?from=tab%3Dda-huy
- ok: filters restored: http://localhost:3000/don-hang?tab=da-huy
- ok: list shows Đã hủy (2)
- ok: browser back returns to list

### TC-15 — Track link — PASS
- ok: tracking url http://localhost:3000/don-hang/SS202612190001/theo-doi

### TC-16 — Signed out redirect — PASS
- ok: redirect next=/don-hang?tab=da-huy&ma=SS
- ok: next URL-encoded: ?next=%2Fdon-hang%3Ftab%3Dda-huy%26ma%3DSS
- ok: returns with query: http://localhost:3000/don-hang?tab=da-huy&ma=SS

### TC-17 — Empty state — PASS
- ok: empty headline
- ok: CTA
- ok: no demo orders leaked
- ok: CTA is a link

### TC-18 — Loading skeleton — PASS
- ok: skeleton/aria-busy observed during load: {"busy":false,"skel":true}
- ok: then list renders

### TC-19 — New order first — PASS
- ok: placed SS202612200003
- ok: new order first: SS202612200003
- ok: two badges + method
- ok: count 16
- ok: after inventory check badge advances:  65W GaN 2 cổng × 1 | Tổng 1 sản phẩm | Trạng thái đơn hàng | Chờ thanh toán | Trạng thái thanh toán | Chờ thanh toán | Thanh toán trực tuyế

### TC-20 — Other user own orders — PASS
- ok: sees only own order: SS202612200003
- ok: no demo orders
- ok: demo order URL -> not found for other user

### TC-21 — Mobile 390 — PASS
- ok: no page overflow (0)
- ok: tabs scroll horizontally {"sw":1011,"cw":390,"ox":"auto"}
- ok: filters open in a dialog/bottom sheet
- ok: sheet anchored to bottom ({"x":0,"y":385,"width":390,"height":459})
- ok: filter from sheet applied (1 cards)
- ok: no overflow after filter

### TC-22 — Semantics — PASS
- ok: each card article labelled by heading with code {"n":10,"ok":true,"nav":"Nhóm đơn hàng","cur":1,"tablist":0}
- ok: tab semantics: nav + aria-current on active (1)
- ok: aria-current moves to active tab
- ok: status conveyed by text label, not colour only
- ok: one h1

## Evidence & method

Screenshots in `qa-evidence/` are named by case ID. No trace archives were kept (no failure needed one). Test scripts lived in a scratch directory outside the repository and were deleted. Redaction: no tokens/credentials are recorded; the only account is the documented demo user.
