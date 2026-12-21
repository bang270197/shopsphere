# QA report — Backlog 0011 storefront phase 3c: order-state screens, mock gateway, gallery

**Ticket:** [backlog/0011-storefront-phase3c-payment-results.md](../../backlog/0011-storefront-phase3c-payment-results.md) · [use-case](use-case.md) · [test-cases](test-cases.md)
**Verdict:** PASS
**Date:** 2026-12-20
**Environment:** local only. Dev cases (all except TC-24/25): dev server `http://localhost:3000` (`next dev`, already running; untouched). Production cases TC-24/25: QA built a production bundle from a scratch COPY of the frontend source (`next build`, Next.js 16.5.1; the product folder and its `.next` were not touched) and ran `next start --port 3100`, then stopped it. Playwright Chromium headless (1366x900 and 390x844) from a scratch workspace; fresh context per scenario; mock demo user and admin from `ui-test-guide.md`. Time travel via the panel "Tua nhanh 15 phút"; stock shortage via `db.shipped[productId]` injected right after clicking "Đặt hàng" (TC-08).

## Results — BA test cases (TC)

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | [qa-evidence/TC-01.png](qa-evidence/TC-01.png) | missing= amount=479.000₫ (order total) countdown 14:58->14:56 formInputs=0 |
| TC-02 | PASS | [qa-evidence/TC-02.png](qa-evidence/TC-02.png) | order SS202612200004; progress shown=false |
| TC-03 | PASS | [qa-evidence/TC-03.png](qa-evidence/TC-03.png) | {"banner":true,"countdown":true,"retry":true,"cancel":true,"payStillPending":true} attemptTimeInPaymentCard=true \| payment card: Thông tin thanh toán \| Phương thức \| Thanh toán trực tuyến mô phỏng (Mock Payment) \| Trạng thái \| Chờ thanh toán \| Tổng tiền hàng \| 449.000₫ \| Phí vận chuyển \| 30.000₫ \| Tổng giá trị đơn hàng \| 479.000₫ \| Lần thanh toán gần nhất không thành công lúc 20/12/2026 20:46. \|  |
| TC-04 | PASS | [qa-evidence/TC-04.png](qa-evidence/TC-04.png) | ng thành công \| Thanh toán thành công — cảm ơn bạn \| Cửa hàng sẽ sớm bắt đầu xử lý đơn hàng. \|  |
| TC-05 | PASS | [qa-evidence/TC-05.png](qa-evidence/TC-05.png) | {"msg":true,"badge":true,"noCountdown":true,"noPay":true} |
| TC-06 | PASS | [qa-evidence/TC-06.png](qa-evidence/TC-06.png) | {"stillExpired":true,"payExpired":true,"refundNotice":true} \| Một giao dịch thanh toán thành công đến lúc 20/12/2026 21:01, sau khi đơn hàng không còn hiệu lực, nên không được ghi nhận. Số tiền sẽ được hoàn lại (mô phỏng). |
| TC-07 | PASS | [qa-evidence/TC-07.png](qa-evidence/TC-07.png) | catalogue availability: before chỉ còn 2 sản phẩm; held chỉ còn 1 sản phẩm; after failed attempt + fast-forward chỉ còn 2 sản phẩm; order expired=true |
| TC-08 | PASS | [qa-evidence/TC-08.png](qa-evidence/TC-08.png) | DOC DRIFT: "Tiếp tục mua sắm" no longer on order page (accepted in ticket 0014 decisions). {"banner":true,"table":true,"pay":true,"noProgress":true,"noPayCancel":true} nav=Quay lại giỏ hàng:1,Quay lại danh sách đơn hàng:1,Tiếp tục mua sắm:0 mainButtons=[] links=["Trang chủ","Đơn hàng của tôi","Sạc nhanh Voltix 65W GaN 2 cổng","Chuột không dây Glide M3 yên tĩnh","Quay lại giỏ hàng","←\nQuay lại danh sách đơn hàng"] |
| TC-09 | PASS | [qa-evidence/TC-09.png](qa-evidence/TC-09.png) | stage 2 progress: true |
| TC-10 | PASS | [qa-evidence/TC-10.png](qa-evidence/TC-10.png) | {"banner":true,"stage3":true,"carrier":true,"tracking":true,"codPending":true} \| admin inventory VOL-00004 (onHand\|held\|avail): confirmed: SKU VOL-00004 \| 898 \| 1 \| 1 đơn \| 897 \| Còn hàng \| Điều chỉnh \| Chi ti; processing: SKU VOL-00004 \| 898 \| 1 \| 1 đơn \| 897 \| Còn hàng \| Điều chỉnh \| Chi ti; shipped: SKU VOL-00004 \| 897 \| 0 \| 897 \| Còn hàng \| Điều chỉnh \| Chi tiết |
| TC-11 | PASS | [qa-evidence/TC-11.png](qa-evidence/TC-11.png) | shipped with empty fields -> banner section: Đơn hàng đang được giao \| Đơn hàng đã được bàn giao cho đơn vị vận chuyển. \| Tiến trình giao hàng \| Đơn hàng đã được xác nhận \| Đã hoàn thành \| 20/12/2026 21:03 \| Đang chuẩn bị hàng \| Đã hoàn thành \| 20/12/2026 21:03 \| Đang giao hàng \| Đang diễn ra \| 20/12/2026 21:03 \| Giao hàng thành công \| Chưa diễn ra \|  \| full-text mentions carrier/tracking labels: null |
| TC-12 | PASS | [qa-evidence/TC-12.png](qa-evidence/TC-12.png) | 'Đã hoàn thành' occurrences=6; COD payment still Chờ thanh toán=true; collect button visible=1 |
| TC-13 | PASS | [qa-evidence/TC-13.png](qa-evidence/TC-13.png) | payment=Thanh toán thành công, order=Đã hoàn thành |
| TC-14 | PASS | [qa-evidence/TC-14.png](qa-evidence/TC-14.png) | deliveryProgress=false deliveryWording=false; banner area:  |
| TC-15 | PASS | [qa-evidence/TC-15b-confirmed-paid.png](qa-evidence/TC-15b-confirmed-paid.png) | a-pending-unpaid: {"dialogConfirm":true,"status":true,"by":true,"when":true,"reason":true,"noPay":true,"noProgress":true} \| Đơn hàng đã hủy \| Bạn đã hủy đơn hàng lúc 20/12/2026 20:49. \| Lý do: Đổi ý \| Lịch sử cập nhật \| Đang kiểm tra tồn kho \| 20/1 \|\| b-confirmed-paid: {"refund":true,"reason":true,"by":true,"noProgress":true} \| Trạng thái thanh toán / Đã hoàn tiền / Đã hoàn tiền / Thông tin hoàn tiền (mô phỏng) / Tổng tiền đã hoàn / Số tiền 479.000₫ sẽ được hoàn lại (mô phỏng). \|\| c-confirmed-cod: {"noPay":true,"by":true,"noProgress":true} |
| TC-16 | PASS | [qa-evidence/TC-16.png](qa-evidence/TC-16.png) | processing state: customer buttons in main = ["Tua nhanh 15 phút","Chuyển sang Đang giao hàng","Cửa hàng hủy đơn"] (only the dev-panel "Cửa hàng hủy đơn" staff simulation). Shipped/completed re-checked below. \| shipped buttons: ["Tua nhanh 15 phút","Xác nhận đã thu tiền COD","Chuyển sang Đã hoàn thành"] \| also verified for completed state (no cancel button). |
| TC-17 | PASS | [qa-evidence/state-rejected.png](qa-evidence/state-rejected.png) | Checked in 12 captured states (pending-payment, failed-attempt, confirmed-paid, expired, rejected, confirmed-cod, processing, shipped, completed, cancelled-unpaid, cancelled-paid, checking-stock): headings "Trạng thái đơn hàng" and "Trạng thái thanh toán" always both present, each with its own badge/value. DOC DRIFT: they are two separate labelled fields inside the "Thông tin chung" card (plus the payment card "Thông tin thanh toán"), not two separate card containers; the use case wording is "cards/badges". |
| TC-18 | PASS | [qa-evidence/state-completed.png](qa-evidence/state-completed.png) | Main content of 12 states scanned for "đánh giá, đổi trả, trả hàng, khiếu nại, đổi hàng": 0 hits. (Footer link "Đổi trả và hoàn tiền" is outside the order screens and covered by 0016.) |
| TC-19 | PASS | [qa-evidence/state-processing.png](qa-evidence/state-processing.png) | Main content of 12 states scanned for raw enum codes (PENDING_PAYMENT, CONFIRMED, SUCCEEDED, REJECTED_OUT_OF_STOCK, EXPIRED, CANCELLED, undefined, NaN …): 0 hits; "(COD)" is a Vietnamese-UI payment-method label. |
| TC-20 | PASS | [qa-evidence/TC-20.png](qa-evidence/TC-20.png) | aria-live=polite regions with text: ["Thanh toán không thành công"]; banner icon present=true |
| TC-21 | PASS | [qa-evidence/TC-21.png](qa-evidence/TC-21.png) | redirected to http://localhost:3000/don-hang/SS202612200003 |
| TC-22 | PASS | [qa-evidence/TC-22.png](qa-evidence/TC-22.png) | back at http://localhost:3000/don-hang/SS202612200003; still pending banner + countdown + pay button |
| TC-23 | PASS | [qa-evidence/TC-23.png](qa-evidence/TC-23.png) | status=ok missing=[] headings=["1. Đang kiểm tra tồn kho","Đang kiểm tra tồn kho","Trạng thái đơn hàng","Trạng thái thanh toán","Đang kiểm tra tồn kho","Trạng thái đơn hàng","Trạng thái thanh toán","2. Chờ thanh toán","Đơn hàng đang chờ thanh toán","Trạng thái đơn hàng","Trạng thái thanh toán","3. Thanh toán thất bại","Thanh toán không thành công","Trạng thái đơn hàng","Trạng thái thanh toán","4. Đơn hàng hết hạn","Đơn hàng đã hết hạn","Trạng thái đơn hàng","Trạng thái thanh toán","Đơn hàng đã hết hạn","Trạng thái đơn hàng","Trạng thái thanh toán","5. Bị từ chối do không đủ tồn kho","Không thể đặt hàng do không đủ tồn kho","Sản phẩm không đủ số lượng","Trạng thái đơn hàng","Trạng thái thanh  |
| TC-24 | PASS | [qa-evidence/TC-24.png](qa-evidence/TC-24.png) | HTTP 404; body text: Bỏ qua và đến nội dung chính \| Hotline 1900 6868 (8:00 đến 22:00 mỗi ngày) \| Tra cứu đơn hàng \| Trung tâm trợ giúp \| ShopSphere \| Tìm kiếm sản phẩm \| Đăng nhập / Đăng ký \| Giỏ hàng \| 0 \| Trang chủ \| D |
| TC-25 | PASS | [qa-evidence/TC-25.png](qa-evidence/TC-25.png) | home panel=0; order page(pending) panel=0 Tua nhanh=0; gateway panel=0; order page(confirmed) panel=0 |
| TC-26 | PASS | [TC-26-390-gallery.png](qa-evidence/TC-26-390-gallery.png) · [TC-26-1366-gallery.png](qa-evidence/TC-26-1366-gallery.png) · [TC-26-390-pending.png](qa-evidence/TC-26-390-pending.png) · [TC-26-390-processing.png](qa-evidence/TC-26-390-processing.png) | 390:gallery:ok; 390:galleryStates=10; 390:pending:ok; 390:gateway:ok; 390:failed:ok; 390:processing:ok; 1366:gallery:ok; 1366:galleryStates=10; 1366:pending:ok; 1366:gateway:ok; 1366:failed:ok; 1366:processing:ok |

**Counts:** 26 passed / 0 failed / 0 blocked (TC + QA combined; TC only: 26 / 0 / 0)

## Failures

None.

## Doc drift (behaviour matches the ticket intent, wording/shape differs from the test case)

- **TC-08:** lists three navigation actions ("Quay lại giỏ hàng", "Quay lại danh sách đơn hàng", "Tiếp tục mua sắm"). The page has the first two only. Ticket 0014 recorded the decision "Tiếp tục mua sắm is not an order action on the detail page" (backlog/0014 decisions). Intent of TC-08 (navigation only, no corrective actions, no progress) holds. use-case.md UC-4 still lists the third action and should be updated.
- **TC-17:** see row: order status / payment status are two labelled badges in the "Thông tin chung" card, not two card containers (layout from 0014).
- **TC-03:** the attempt time is shown as "Lần thanh toán gần nhất không thành công lúc dd/mm/yyyy hh:mm." in the payment card (matches intent).
- `ui-test-guide.md` SF-74 (already reported in the earlier smoke) still says Mock Payment goes straight to the gateway; the app goes via the order page and "Thanh toán ngay" (consistent with 0010/0011).

## Not verified

- Natural (un-fast-forwarded) 15-minute expiry (TC-05 "or wait") was not waited out; only the panel fast-forward. The live countdown ticking (14:58 → 14:56) was verified.
- Screen-reader announcement itself (TC-20): only the `aria-live="polite"` region and icon + headline text were verified, not an actual screen reader.
- Tablet viewports; real gateway/backend (out of scope).

## Notes

- No FAIL. All 26 TC (P0/P1/P2) passed (two with doc drift noted above).
- TC-24: production `/dev/trang-thai-don-hang` returns HTTP 404 with the standard not-found page; TC-25: no "Công cụ mô phỏng" on `/`, the pending/confirmed order pages and the gateway in the production build.
- TC-10: physical stock (admin inventory VOL-00004) stayed 898 while confirmed/processing and dropped to 897 only at "Đang giao hàng"; held 1→0.
- TC-06: late success shows "Một giao dịch thanh toán thành công đến lúc …, sau khi đơn hàng không còn hiệu lực, nên không được ghi nhận. Số tiền sẽ được hoàn lại (mô phỏng)."
