# Test cases — Storefront: order detail page

**Ticket:** [backlog/0014-storefront-order-detail.md](../../backlog/0014-storefront-order-detail.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
`/don-hang/[ma]` as the full detail page: status banner, five information groups, actions, access control, snapshot. Seeded demo orders in every status plus a freshly placed order. Browser, dev server, 1366 and 390.

## Use cases (IDs the use-case doc must follow)
- UC-1 View order information (general, products, delivery, payment) · UC-2 See delivery information as staff enter it · UC-3 Cancel an order · UC-4 Pay again · UC-5 Navigate (track, back to list) · UC-6 Access control · UC-7 Refund information

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 | Demo user, a confirmed order | 1. Open its detail page | `<h1>` = "Đơn hàng <mã>" (contains the order code); five groups present: general (code, date, order status, payment status as two labelled badges), products, delivery, payment, actions |
| TC-02 | P0 | UC-1 | As TC-01 | 1. Check the products | Each line: image, name, SKU (variant SKU if variant), variant options, quantity, unit price at order time (list price struck through if a sale applied), line total |
| TC-03 | P0 | UC-1 | As TC-01 | 1. Check the payment group | Method, payment status, "Tổng tiền hàng", "Phí vận chuyển" ("Miễn phí" when 0), no discount line if 0, bold "Tổng giá trị đơn hàng" = subtotal + shipping; COD pending note "Thanh toán khi nhận hàng — số tiền cần thanh toán: …" |
| TC-04 | P0 | UC-1 | Order placed; then the product price and the address book are changed | 1. Reopen the order | Everything unchanged (snapshot): prices, name, address |
| TC-05 | P1 | UC-1 | A product that no longer exists | 1. Look at the product name | Plain text, not a broken link; existing product → link to the live page |
| TC-06 | P0 | UC-2 | Confirmed order | 1. Check delivery group | Recipient, phone, address from the snapshot; method "Giao hàng tiêu chuẩn"; note "Thông tin vận chuyển sẽ được cập nhật khi đơn hàng được giao cho đơn vị vận chuyển" |
| TC-07 | P0 | UC-2 | Shipped order WITH staff data (seed) | 1. Check delivery group | Carrier, tracking code, estimated date shown only as entered |
| TC-08 | P0 | UC-2 | Shipped order WITHOUT staff data (seed) | 1. Check delivery group | No carrier/code/date invented; text "Cửa hàng chưa cập nhật thông tin đơn vị vận chuyển." |
| TC-09 | P0 | UC-3 | COD order `Đã xác nhận` | 1. "Hủy đơn hàng" 2. Pick a reason 3. Confirm | Confirmation dialog explains the effect; toast; page becomes "Đã hủy" with who/when/reason; "Không phát sinh thanh toán" if never paid |
| TC-10 | P0 | UC-3, UC-7 | Mock-paid `Đã xác nhận` order | 1. Cancel it | Cancelled; refund info shown (amount, date, reason), total refunded and remaining paid amount |
| TC-11 | P0 | UC-3 | Order in `Đang xử lý` or later | 1. Look for cancel | No "Hủy đơn hàng" button (hidden, not disabled) |
| TC-12 | P1 | UC-3 | Dialog open on a confirmed order; staff moves it to processing (simulation panel in another tab) | 1. Confirm cancel | Refused with "Đơn hàng đã chuyển sang bước xử lý nên không thể hủy"; page refreshes |
| TC-13 | P0 | UC-4 | Mock order `Chờ thanh toán`, hold valid, no attempt | 1. Check actions | "Thanh toán ngay" → gateway; also cancel, track, back |
| TC-14 | P0 | UC-4 | After one failed attempt | 1. Check actions | Label "Thanh toán lại" |
| TC-15 | P0 | UC-4 | Fast-forward past 15 min | 1. Watch the page | Flips to expired view by itself; no pay button; no cancel; countdown gone |
| TC-16 | P1 | UC-4 | COD order | 1. Look for pay button and "Chuyển sang COD" | Neither shown |
| TC-17 | P0 | UC-5 | List → detail | 1. "Theo dõi đơn hàng" (only where allowed) 2. "Quay lại danh sách đơn hàng" | Tracking opens; back returns to the list with earlier filters |
| TC-18 | P0 | UC-6 | Signed out | 1. Open any order URL | Redirect to `/dang-nhap?next=/don-hang/<mã>` (a `?from=` is not kept on the detail page) |
| TC-19 | P0 | UC-6 | Signed in as user B | 1. Open user A's order code; a made-up code | Both give the not-found page (no hint the order exists) |
| TC-20 | P0 | UC-7 | Seeded `Đã hoàn tiền một phần` order | 1. Check refund ledger | Each refund (date, amount, reason), total refunded, remaining paid amount correct |
| TC-21 | P1 | UC-7 | Refunded payment with no refund records | 1. Open it | "Chưa có khoản hoàn tiền nào được ghi nhận." |
| TC-22 | P0 | UC-1 | Orders `Bị từ chối do hết hàng`, `Đã hết hạn`, `Đang kiểm tra tồn kho` | 1. Open each | Banner and explanation per 0011; rejected shows per-line requested vs available table; no delivery progress; only allowed navigation |
| TC-23 | P0 | UC-1 | Every seeded status | 1. Scan text | No raw enum codes; no review/return/complaint features |
| TC-24 | P1 | UC-1 | 1366 and 390 | 1. View a confirmed and a shipped order | Desktop two columns with sticky payment/actions; mobile single column, products stacked, actions at the bottom; no overflow |
| TC-25 | P2 | UC-1 | Any | 1. Check landmarks | Sections are labelled landmarks; keyboard reachable actions |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Demo user and 15 seeded orders (see the 0013 test cases); a second user for TC-19; fresh checkout order via 0010. Panel "Công cụ mô phỏng" for staff transitions and fast-forward.

## Out of scope
Print styles, tracking screen (0015), admin, backend.
