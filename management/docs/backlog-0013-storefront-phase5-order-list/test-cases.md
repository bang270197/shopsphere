# Test cases — Storefront: customer order list

**Ticket:** [backlog/0013-storefront-phase5-order-list.md](../../backlog/0013-storefront-phase5-order-list.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
`/don-hang`: cards, tabs, search, filters, paging, empty states, track-button rule. Demo user has 15 seeded orders (tab counts expected: Tất cả 15 · Chờ thanh toán 1 · Đã xác nhận 2 · Đang xử lý 2 · Đang giao hàng 2 · Đã hoàn thành 3 · Đã hủy 2; three further orders have no tab: Đang kiểm tra tồn kho, Đã hết hạn, Bị từ chối do hết hàng). Browser, dev server, 1366 and 390.

## Use cases (IDs the use-case doc must follow)
- UC-1 View my orders (newest first, card content) · UC-2 Browse by tab · UC-3 Search by order code · UC-4 Filter by status, payment status, date range · UC-5 Open detail / tracking from a card · UC-6 Empty and no-match states, paging

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 | Demo user | 1. Open `/don-hang` | First 10 orders newest first (placed-at descending); "Đang hiển thị 10 / 15 đơn hàng"; "Xem thêm" loads the rest |
| TC-02 | P0 | UC-1 | As TC-01 | 1. Inspect one card | Code (monospace), "Đặt lúc dd/MM/yyyy HH:mm", first-line thumbnail, first product "× quantity" and "và N sản phẩm khác" when more, total from the snapshot, payment method label, TWO separate badges (order status, payment status), "Xem chi tiết" |
| TC-03 | P0 | UC-1 | As TC-01 | 1. Scan all card text | No raw enum codes; Vietnamese only; cancelled or rejected orders whose payment never succeeded show "Không phát sinh thanh toán"; expired orders keep the badge "Thanh toán hết hạn" |
| TC-04 | P0 | UC-2 | As TC-01 | 1. Click each tab | Counts as listed in Scope; each tab shows only its single status (1:1) |
| TC-05 | P0 | UC-2 | As TC-01 | 1. On "Tất cả" find the three tab-less statuses | They appear under "Tất cả" and via the status filter; never inside "Đã hủy" |
| TC-06 | P0 | UC-3 | As TC-01 | 1. Search a code in lowercase / with spaces / by a partial fragment | Matching order(s) found; URL has `ma=` |
| TC-07 | P1 | UC-3, UC-6 | As TC-01 | 1. Search a code that does not exist | "No match" state shows what was searched and "Xóa bộ lọc" |
| TC-08 | P0 | UC-4 | "Tất cả" tab | 1. Status dropdown: each of the nine statuses | Correct orders only; dropdown is only on the "Tất cả" tab |
| TC-09 | P0 | UC-4 | As TC-01 | 1. Payment-status filter: Chờ thanh toán, Thanh toán thành công, Thanh toán hết hạn, Đã hoàn tiền, Đã hoàn tiền một phần | Correct orders for each, including the partially-refunded seed |
| TC-10 | P1 | UC-4 | As TC-01 | 1. Presets 7 / 30 / 90 ngày 2. Custom range 3. Same-day range 4. From later than To | Presets and ranges filter correctly (inclusive); inverted range shows a Vietnamese error, not silently dropped |
| TC-11 | P1 | UC-4 | As TC-01 | 1. Combine tab + search + payment + date 2. Check chips 3. "Xóa bộ lọc" | Filters combine (AND); chips show active filters; clearing resets; counts consistent |
| TC-12 | P1 | UC-4 | Filters applied | 1. Reload 2. Back button 3. Copy URL into a new tab | State preserved (`ma`, `tab`, `tt_don`, `tt_tt`, `tu`, `den`, `trang` in the URL; values are Vietnamese slugs such as `tab=da-huy`, `tt_tt=thanh-cong`) |
| TC-13 | P0 | UC-5 | As TC-01 | 1. Check "Theo dõi đơn hàng" per order | Shown for Chờ thanh toán, Đã xác nhận, Đang xử lý, Đang giao, Hoàn thành, Đã hủy, Hết hạn; NOT for Đang kiểm tra tồn kho and Bị từ chối do hết hàng |
| TC-14 | P0 | UC-5 | As TC-01 | 1. "Xem chi tiết" 2. Go back | Opens `/don-hang/<mã>`; "Quay lại danh sách đơn hàng" restores the list filters |
| TC-15 | P1 | UC-5 | As TC-01 | 1. "Theo dõi đơn hàng" | Opens `/don-hang/<mã>/theo-doi` |
| TC-16 | P0 | UC-1 | Signed out | 1. Open `/don-hang?tab=...` | Redirect to `/dang-nhap?next=` with the URL-encoded `/don-hang?...` incl. the query (decode before comparing); returns there after sign-in |
| TC-17 | P1 | UC-6 | A fresh user without orders | 1. Open `/don-hang` | "Bạn chưa có đơn hàng nào" + "Bắt đầu mua sắm" |
| TC-18 | P1 | UC-6 | Loading | 1. Throttle and reload | Skeleton shown, then the list |
| TC-19 | P1 | UC-1 | Place a new order via checkout | 1. Open `/don-hang` | New order is first with the correct badges |
| TC-20 | P1 | UC-1 | Another user's orders | 1. Sign in as a different user | Sees only their own orders |
| TC-21 | P1 | UC-1..6 | Viewport 390px | 1. Tabs scroll horizontally; filters open in a bottom sheet | No page overflow; usable |
| TC-22 | P2 | UC-1 | Any | 1. Check semantics | Each card is an `<article>` with the order code as heading; tabs with `aria-current`/tablist; status not colour-only |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Demo user (`minhanh@example.vn` / `matkhau123`) with the 15 seeded orders (written once to the mock db; use a fresh profile). For a user with no orders, sign up a new account.

## Out of scope
Pay-now/cancel/reorder from the list, invoices, order notes; detail and tracking behaviour (0014, 0015).
