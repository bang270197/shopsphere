# Test cases — Storefront phase 3c: order-state screens, mock gateway, state gallery

**Ticket:** [backlog/0011-storefront-phase3c-payment-results.md](../../backlog/0011-storefront-phase3c-payment-results.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
The ten order-state banners, simulated gateway `/thanh-toan/cong-thanh-toan/[ma]`, hold countdown, simulation panel ("Công cụ mô phỏng"), dev-only gallery `/dev/trang-thai-don-hang`. Surface: `app`, dev server for panel/gallery cases; production build (`next start`) for TC-24/25. Contract (state machine, reservations) is ticket 0010.

## Use cases (IDs the use-case doc must follow)
- UC-1 Pay a Mock Payment order at the simulated gateway (success)
- UC-2 Payment fails, retry within the hold
- UC-3 Hold expires; order expires; late payment is ignored
- UC-4 Order rejected for stock (reason table)
- UC-5 Staff progress shown to the customer (processing → shipped → completed)
- UC-6 Customer cancels an order
- UC-7 Mock-only tools and state gallery (reviewers/testers)

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 | Mock Payment order in `PENDING_PAYMENT` | 1. On the order page click "Thanh toán ngay" | Opens gateway page labelled "Cổng thanh toán mô phỏng — không phát sinh giao dịch thật", shows order code, amount equal to the snapshot total, live countdown, buttons "Thanh toán thành công", "Thanh toán thất bại", "Hủy và quay lại"; no card fields |
| TC-02 | P0 | UC-1 | At the gateway | 1. Click "Thanh toán thành công" | Order "Đã xác nhận", payment "Thanh toán thành công"; banner "Thanh toán thành công — cảm ơn bạn"; no delivery progress shown |
| TC-03 | P0 | UC-2 | At the gateway | 1. Click "Thanh toán thất bại" | Back on the order page: banner "Thanh toán không thành công", hold countdown, attempt time in payment card, buttons "Thanh toán lại" and "Hủy đơn hàng"; payment status still "Chờ thanh toán" |
| TC-04 | P0 | UC-2 | After TC-03 | 1. "Thanh toán lại" 2. Success | Order confirmed as in TC-02 |
| TC-05 | P0 | UC-3 | Mock Payment order pending | 1. Panel "Tua nhanh 15 phút" (or wait) | Page flips by itself to "Đơn hàng đã hết hạn" with "Thanh toán đã hết hạn. Hàng đã được nhả về kho."; badge "Thanh toán hết hạn" visible; no countdown, no pay button |
| TC-06 | P0 | UC-3 | Order expired (TC-05) | 1. Panel "Gửi giao dịch thành công đến muộn" | Order stays "Đã hết hạn", payment stays expired; notice that the payment will be refunded (mô phỏng); order not revived |
| TC-07 | P1 | UC-3 | Failed attempt then expiry | 1. TC-03 2. Fast-forward 15 min | Order expires as TC-05; reservation released (availability back to catalogue figure) |
| TC-08 | P0 | UC-4 | Order rejected for stock (setup as ticket 0010 TC-22: inject the shortage after clicking "Đặt hàng") | 1. Open the rejected order | Banner "Không thể đặt hàng do không đủ tồn kho"; per-line table requested vs available; payment "Không phát sinh thanh toán"; only navigation ("Quay lại giỏ hàng", "Quay lại danh sách đơn hàng"; "Tiếp tục mua sắm" is no longer on the order page since 0014); no delivery progress |
| TC-09 | P0 | UC-5 | Confirmed COD order | 1. Panel: "Chuyển sang Đang xử lý" | Banner "Đơn hàng đang được xử lý"; delivery progress appears at stage 2 |
| TC-10 | P0 | UC-5 | Processing order | 1. Panel "Chuyển sang Đang giao hàng" with carrier and tracking code 2. Check stock availability | Banner "Đơn hàng đang được giao"; stage 3; carrier/tracking shown; COD payment still "Chờ thanh toán"; physical stock drops by the ordered quantity only now |
| TC-11 | P1 | UC-5 | Processing order | 1. Handover with empty carrier/tracking/date | Nothing invented: no carrier, code or date appears |
| TC-12 | P0 | UC-5 | Shipped COD order | 1. Panel "Chuyển sang Đã hoàn thành" | Banner "Đơn hàng đã hoàn thành"; all progress done; COD payment still "Chờ thanh toán" until "Xác nhận đã thu tiền COD" |
| TC-13 | P1 | UC-5 | Completed COD order | 1. "Xác nhận đã thu tiền COD" | Payment becomes "Thanh toán thành công"; order status unchanged |
| TC-14 | P0 | UC-5 | Confirmed order, payment succeeded | 1. Inspect order page | No delivery progress, no "đang giao" wording (payment success says nothing about delivery) |
| TC-15 | P0 | UC-6 | Order in `PENDING_PAYMENT` or `CONFIRMED` | 1. "Hủy đơn hàng" 2. Pick a reason, confirm | Dialog asks to confirm; order "Đã hủy" with who ("Bạn"), when, reason; if paid, refund info; if not, "Không phát sinh thanh toán"; no delivery progress for an order never processed |
| TC-16 | P1 | UC-6 | Order in `PROCESSING` or later (customer) | 1. Look for a cancel button | No customer cancel action |
| TC-17 | P0 | UC-2..6 | Any order state | 1. Check order page | Order status and payment status always shown as two separate fields/badges (under "Thông tin chung" and the payment card) with headings "Trạng thái đơn hàng" / "Trạng thái thanh toán" |
| TC-18 | P0 | UC-1..6 | Any order page | 1. Search the main content for review, return/exchange, complaint, "đổi trả" | No such text or buttons inside the order screens |
| TC-19 | P1 | UC-1..6 | Any order page | 1. Scan text | No raw codes; all Vietnamese |
| TC-20 | P1 | UC-2 | At banner state 2 or 3 | 1. Check accessibility | Icon + headline text carry the state (not colour only); `aria-live="polite"` announces changes |
| TC-21 | P1 | UC-1 | Order not in `PENDING_PAYMENT` (e.g. confirmed) | 1. Open its gateway URL | Redirected to the order page |
| TC-22 | P1 | UC-1 | At the gateway | 1. "Hủy và quay lại" | Back to the order page; order still `PENDING_PAYMENT`, hold continues |
| TC-23 | P1 | UC-7 | Dev server | 1. Open `/dev/trang-thai-don-hang` | All ten states render (COD and Mock where both exist) from fixtures |
| TC-24 | P0 | UC-7 | Production build (`next build` + `next start`) | 1. Open `/dev/trang-thai-don-hang` | 404 with no gallery text |
| TC-25 | P0 | UC-7 | Production build | 1. Open `/` and an order page | No "Công cụ mô phỏng" panel visible |
| TC-26 | P2 | UC-1..6 | Viewports 390px and 1366px | 1. View each state | No overflow; banner and cards readable |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Same demo user and seeded data as ticket 0010. Time travel through the simulation panel (dev). Stock shortage via `db.shipped[productId]` in `shopsphere.mock-db`.

## Out of scope
Orders list (0013), detail layout (0014), tracking screen (0015, `/don-hang/[ma]/theo-doi` is a placeholder), real gateway, backend. The footer link "Đổi trả và hoàn tiền" is covered by 0016.
