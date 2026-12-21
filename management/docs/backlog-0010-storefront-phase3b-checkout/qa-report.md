# QA report — Backlog 0010 storefront phase 3b: checkout and order placement

**Ticket:** [backlog/0010-storefront-phase3b-checkout.md](../../backlog/0010-storefront-phase3b-checkout.md) · [use-case](use-case.md) · [test-cases](test-cases.md) · [api-design-app](api-design-app.md)
**Verdict:** PASS
**Date:** 2026-12-20
**Environment:** local only. Dev server `http://localhost:3000` (Next.js 16.5.1 `next dev`, already running; not started or stopped by QA). Mock adapter, data in `localStorage` (`shopsphere.mock-db`, `shopsphere.cart`). Playwright (Chromium, headless, 1366x900; 390x844 for mobile) run from a scratch workspace outside `../projects/*`; a fresh browser context (clean localStorage) per scenario; demo user `minhanh@example.vn`, admin `admin@shopsphere.vn` (mock accounts from `ui-test-guide.md`). Stock shortages injected through `db.shipped[productId]` AFTER clicking "Đặt hàng" (TC-22) and BEFORE the click (TC-28) as the test data section prescribes.

## Results — BA test cases (TC)

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | [qa-evidence/TC-01.png](qa-evidence/TC-01.png) | redirect http://localhost:3000/dang-nhap?next=%2Fthanh-toan -> http://localhost:3000/dang-nhap?next=%2Fthanh-toan |
| TC-02 | PASS | [qa-evidence/TC-02.png](qa-evidence/TC-02.png) | http://localhost:3000/gio-hang |
| TC-03 | PASS | [qa-evidence/TC-03.png](qa-evidence/TC-03.png) | redirected to http://localhost:3000/gio-hang \| cart text: Sản phẩm không còn trong danh mục / Sản phẩm này không còn được bán và không được tính vào tạm tính. Hãy xóa khỏi giỏ hàng để tiếp tục thanh toán. / Có 1 sản phẩm không thể mua. Hãy xóa chúng khỏi giỏ hàng để tiếp tục thanh toán. \| checkout CTA count=1 disabled=true |
| TC-04 | PASS | [qa-evidence/TC-04.png](qa-evidence/TC-04.png) | missing: sticky=true radios=[["delivery-address",true],["delivery-address",false],["payment-method",true],["payment-method",false]] \| mobile 390px: overflow=false fixedBars=[] -> collapsed bottom bar "Tổng cộng ▾ (xem chi tiết) 827.000₫ + Đặt hàng" visible (TC-26-390-viewport.png) |
| TC-05 | PASS | [qa-evidence/TC-05.png](qa-evidence/TC-05.png) | Giao đến Nguyễn Minh Anh, Số 12 ngõ 68 Trần Thái Tông, Phường Dịch Vọng, Quận Cầu Giấy, Hà Nội => Giao đến Nguyễn Minh Anh, Tầng 7, 45 Lê Thánh Tôn, Phường Bến Nghé, Quận 1, TP. Hồ Chí Minh |
| TC-06 | PASS | [qa-evidence/TC-06.png](qa-evidence/TC-06.png) | inCheckout=true inAccount=true radios=3 |
| TC-07 | PASS | [qa-evidence/TC-07.png](qa-evidence/TC-07.png) | 912345678:true:true:Số điện thoại/Số điện thoại gồm 10 chữ số và bắt đầu bằng 0. \| 091234567:true:true:Số điện thoại/Số điện thoại gồm 10 chữ số và bắt đầu bằng 0. \| 0912abc678:true:true:Số điện thoại/Số điện thoại gồm 10 chữ số và bắt đầu bằng 0. |
| TC-08 | PASS | [qa-evidence/TC-08.png](qa-evidence/TC-08.png) | edited=true defaults=1 count 3->2 defaults=1 |
| TC-09 | PASS | [qa-evidence/TC-09.png](qa-evidence/TC-09.png) | cards 2 checked after delete=0 disabled=true msg=true |
| TC-10 | PASS | [qa-evidence/TC-10.png](qa-evidence/TC-10.png) | summary: Tóm tắt đơn hàng \| Tạm tính (1 sản phẩm) \| 449.000₫ \| Phí vận chuyển \| 30.000₫ \| Tổng cộng \| 479.000₫ \|  amounts:449.000₫,590.000₫,479.000₫,30.000₫,51.000₫ |
| TC-11 | PASS | [qa-evidence/TC-11.png](qa-evidence/TC-11.png) | Tóm tắt đơn hàng \| Tạm tính (2 sản phẩm) \| 638.000₫ \| Phí vận chuyển \| Miễn phí \| Tổng cộng \| 638.000₫ \|  |
| TC-12 | PASS | [qa-evidence/TC-12.png](qa-evidence/TC-12.png) | PDP: 149.000₫ Mã SKU: BAS-00021-05 Tình trạng Còn hàng; cart=[{"productId":"p021","variantSku":"BAS-00021-05","quantity":1},{"productId":"p004","quantity":1}]; checkout text: Sản phẩm trong đơn \| Sửa giỏ hàng \| Áo thun nam cotton cổ tròn Basico \| Màu sắc: Đen · Kích cỡ: M \| Mã SKU: BAS-00021-05 \| Đơn giá \| 149.000₫ \| Giá gốc \| 199.000₫ \| Giảm \| -25% \| Số lượng \| × 1 \| Thành tiền \| 149.000₫ \| Sạc nhanh Voltix 65W GaN 2 cổng \| Mã SKU: VOL-00004 \| Đơn giá \| 449.000₫ \| Giá gốc \| 590.000₫ \| Giảm \| -24% \| Số lượng \| × 1 \| Thành tiền \| 449.000₫ \| Giá và thành tiền do hệ thống tính từ danh mục sản phẩm. Để đổi số lượng, hãy quay lại giỏ hàng. \| 3 \|  SUMMARY Tóm tắt đơn h |
| TC-13 | PASS | [qa-evidence/TC-13.png](qa-evidence/TC-13.png) | editable controls in main (excluding radios): [] |
| TC-14 | PASS | [qa-evidence/TC-14.png](qa-evidence/TC-14.png) | code=SS202612200003 duringCheck=true |
| TC-15 | PASS | [qa-evidence/TC-15.png](qa-evidence/TC-15.png) | orderHeading=true payHeading=true 'Đã xác nhận' x1 'Chờ thanh toán' x2 codeDate=true; (VN date may differ from UTC) |
| TC-16 | PASS | [qa-evidence/TC-16.png](qa-evidence/TC-16.png) | cart=[] |
| TC-17 | PASS | [qa-evidence/TC-17.png](qa-evidence/TC-17.png) | neverSuccessBanner=true holdText=true orderStatus="Chờ thanh toán" x3 |
| TC-18 | PASS | [qa-evidence/TC-18.png](qa-evidence/TC-18.png) | checkoutTotal=638.000₫ orderTotalMatch=true missing= afterReload=true |
| TC-19 | PASS | [qa-evidence/TC-19.png](qa-evidence/TC-19.png) | catalog now 159.000₫ on PDP=true; order page still shows 189.000₫=true shows159=false |
| TC-20 | PASS | [qa-evidence/TC-20.png](qa-evidence/TC-20.png) | untampered=827.000₫ tampered=827.000₫ orderTotalShows=true expected=449000+2*189000=827000 |
| TC-21 | PASS | [qa-evidence/TC-21.png](qa-evidence/TC-21.png) | main: Không thể tải đơn hàng \| Dữ liệu đơn hàng không thể xác minh. Vui lòng thử lại sau. \| Về trang chủ |
| TC-22 | PASS | [qa-evidence/TC-22.png](qa-evidence/TC-22.png) | {"banner":true,"status":true,"pay":true,"table":true} \| Không thể đặt hàng do không đủ tồn kho \| Một số sản phẩm không còn đủ số lượng. Bạn chưa bị tính tiền. \| Sản phẩm không đủ số lượng \| Sản phẩm	Bạn yêu cầu	Hiện có \| Sạc nhanh Voltix 65W GaN 2 cổng	2	0 \|  |
| TC-23 | PASS | [qa-evidence/TC-23.png](qa-evidence/TC-23.png) | oldTotal=479.000₫ orders 16->16 confirmButton=1 url=http://localhost:3000/don-hang/SS202612200004 confirm->SS202612200004 total line: 459.000₫ |
| TC-24 | PASS | [qa-evidence/TC-24.png](qa-evidence/TC-24.png) | orders 15 -> after dblclick 16 -> after back/forward 16; url http://localhost:3000/don-hang/SS202612200003 |
| TC-25 | PASS | [qa-evidence/TC-25.png](qa-evidence/TC-25.png) | order page (main) raw code: none |
| TC-26 | PASS | - | 390:overflow=false bottomBar:Tổng cộng ▾ (xem chi tiết)827.000₫Đặt hàng 1366:overflow=false |
| TC-27 | PASS | [qa-evidence/TC-27.png](qa-evidence/TC-27.png) | PDP before="chỉ còn 2 sản phẩm" after="chỉ còn 1 sản phẩm"; admin row: SKU ROL-00030 \| 2 \| 1 \| 1 đơn \| 1 \| Sắp hết hàng \| Điều chỉnh \| Chi tiết |
| TC-28 | PASS | [qa-evidence/TC-28.png](qa-evidence/TC-28.png) | partial shortage (cart qty 2, available 1): stays on /thanh-toan, notice "Một số sản phẩm không đủ số lượng ... bạn chọn 2, hiện chỉ còn 1", orders 15->15. NOTE: when available is 0 (sold out) the click lands on /gio-hang with line flagged "Hết hàng" instead (cart guard, UC-1); no order stored either way. |

## Results — QA's own cases (QA)

| ID | Status | Evidence | Notes |
|---|---|---|---|
| QA-01 | PASS | [qa-evidence/QA-01.png](qa-evidence/QA-01.png) | variant NOV-00001-04: PDP price 8.990.000₫; checkout unit 8.990.000₫ x2 = line 17.980.000₫ |
| QA-02 | PASS | - | Console / page errors across checkout → order → gateway(fail) → gallery → COD order: 0. |

**Counts:** 30 passed / 0 failed / 0 blocked (TC + QA combined; TC only: 28 / 0 / 0)

## Failures

None.

## Doc drift (behaviour matches the ticket intent, wording/shape differs from the test case)

- **TC-11:** expects shipping "free (0₫)"; the app shows the word "Miễn phí" instead of "0₫" (total = subtotal is correct). Wording only.
- **TC-28:** with a partial shortage (cart qty 2, available 1) the checkout stays on `/thanh-toan` and shows the inline notice "Một số sản phẩm không đủ số lượng … bạn chọn 2, hiện chỉ còn 1" as written. When the product is completely sold out (available 0) the click lands on `/gio-hang` with the line flagged "Hết hàng" (the UC-1 guard "line that can no longer be bought → cart"), still with no order stored. Consistent with the use case; the test case could name which shortage it means.
- **TC-25:** the site footer (all pages) lists payment chips "COD", "Chuyển khoản / QR", "Ví điện tử", "Thẻ". "COD" is a standard term, not an enum leak; the checkout/order content itself has no raw enum code.
- **TC-15:** the order code date part is the Vietnam date (matches the run date here).

## Not verified

- Real backend / real payment gateway (out of scope).
- Hydration/console warnings were sampled only for one flow (checkout → order → gateway → gallery: 0 errors, QA-02 below), not for every case.
- TC-24 back/forward covers one back+forward cycle; closing the tab inside the 1.5 s check window is out of scope.
- Tablet viewports (only 390 and 1366 were run).

## Notes

- No FAIL: the BA's 28 cases passed. QA-02 (extra): console/page errors across a Mock Payment failure flow, the gallery and a COD order: none.
- TC-21 tampered `total` → page shows "Không thể tải đơn hàng / Dữ liệu đơn hàng không thể xác minh." and no amount.
- TC-23 after re-confirming, the order is placed at the new price (429.000₫ + 30.000₫ = 459.000₫ shown), no order existed at the old price.
- TC-19 / TC-23 changed prices were made through the admin product form (`/admin/san-pham/pNNN`, sale price) in a second tab of the same context.
