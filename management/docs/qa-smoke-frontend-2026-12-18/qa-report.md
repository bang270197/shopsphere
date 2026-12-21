# QA report — ShopSphere frontend (storefront + back-office), smoke run against the ui-test-guide

**Tickets in scope:** backlog 0006–0023 (all "Awaiting Owner"), bug 0001 — see `backlog/STATUS.md`, `bugs/STATUS.md`
**Verdict:** BLOCKED (formal) — **no P0/P1 failure found in anything that could be run**
**Date:** 2026-12-18
**Environment:** local only. `http://localhost:3000`, Next.js **dev** server (a `node` process, PID 18264, already running on :3000 when I started; I did not start or stop it). Chromium (Playwright 1.x) headless, desktop 1366x900 plus one mobile pass at 390x844. Mock adapter (no backend, data in `localStorage`). Fresh browser context per script.

## Why BLOCKED, and what I did instead

`docs/` contains only `INDEX.md`. **No ticket has a `use-case.md` or `test-cases.md`**, and no ticket is queued for QA (all are "Awaiting Owner"). Under the QA rules that is `BLOCKED` for every Feature ticket; I did not invent BA test cases.

The PM asked me to test against `docs/<kind>-NNNN-slug/` where it exists and to smoke-test the rest. Nothing exists, so the **whole run is smoke**. As the closest written source I used the frontend's own `frontend/documents/ui-test-guide.md` (case IDs `SF-`, `AD-`, `X-`) and cross-checked behaviour against the ticket bodies (0010, 0011, 0013, 0014). Those IDs are not BA test cases and carry no P0/P1/P2 priority, so the verdict rule cannot be applied to them formally. The one `QA-` style extra is the mobile pass.

## Results (grouped; every row was executed and observed unless Status says otherwise)

Evidence: `qa-evidence/<ID>.png` (screenshot taken at the end of each check; file names follow the ID, a few carry a suffix). Case IDs containing `/` were saved in sub-folders of the same name.

| ID | Status | Notes |
|---|---|---|
| SF-01 home | PASS | header, categories, flash sale, featured products; 0 console errors |
| SF-02 mega-menu → category | PASS | |
| SF-04 not-found | PASS | Vietnamese page with "Về trang chủ"; HTTP 404 |
| SF-05 footer/header pages | PASS | `/ho-tro/...`, `/ve-chung-toi`, `/khuyen-mai`, `/hang-moi`, `/flash-sale` all 200. **`/khuyen-mai`, `/hang-moi`, `/flash-sale` are "Trang đang được xây dựng" placeholders** (not dead links) |
| SF-12 price range / in-stock filter | PASS | URL gets `gia_min/gia_max`, `tinh_trang=con-hang`; results within range (11.49M, 16.49M); 5 → 4 with in-stock |
| SF-13 clear filter | PASS | |
| SF-14 sort asc/desc | PASS | 189k→22.99M and reverse, verified on card prices |
| SF-15 / SF-16 URL state, Back | PASS | |
| SF-17 mobile filter sheet | PASS | 390px |
| SF-18 / SF-19 search without diacritics, no results | PASS | "dien thoai" → 5 results |
| SF-20 out-of-stock card | PASS | "Hết hàng" card has no add-to-cart button |
| SF-30–32 product detail | PASS | gallery, SKU, stock, specs, related; sale price + `-24%` |
| SF-35 quantity bounds | PASS | min 1, max 10 |
| SF-36 add to cart | PASS | toast "Đã thêm vào giỏ hàng", cart badge increments |
| SF-37 / SF-38 low / no stock | PASS | "chỉ còn 4 sản phẩm"; out-of-stock add button disabled |
| SF-39 mobile sticky bar | PASS | |
| SF-40/41, SF-43, SF-46 cart | PASS | line total updates (378.000₫), remove + "Hoàn tác" restores, survives reload |
| SF-48, SF-56, SF-80 auth guards | PASS | redirect to `/dang-nhap?next=...` |
| SF-50, SF-51, SF-52, SF-53, SF-54, SF-55 login | PASS | email + phone login, generic wrong-password message, `next=//evil.com` stays on site, logout keeps cart |
| SF-57, SF-58, SF-59 register | PASS | per-field Vietnamese errors; duplicate email and phone rejected; valid sign-up lands on `/tai-khoan` |
| SF-62 no plaintext password | PASS | `shopsphere.mock-db` has salt/hash, no `matkhau123` |
| SF-70/72 checkout page | PASS | no editable price/total inputs; "không thể chỉnh sửa" note |
| SF-73 COD order | PASS | passes through "Đang kiểm tra tồn kho", then "Đặt hàng thành công / Bạn sẽ thanh toán khi nhận hàng"; cart emptied |
| SF-74/75/76 mock payment | PASS (note) | Mock order lands on the order page with "Thanh toán ngay", then the gateway ("Cổng thanh toán mô phỏng — không phát sinh giao dịch thật", no card fields). **The guide says it redirects straight to the gateway; ticket 0010 says the order page, so the guide is stale.** Fail → "Thanh toán không thành công" + countdown + "Thanh toán lại"/"Hủy đơn hàng"; retry-success → "Đã xác nhận" |
| SF-81 order list | PASS (note) | 15 seeded orders (ticket 0013 says 15; the guide says ~14) with separate order/payment badges |
| SF-82 tabs | PASS (partial) | only the "Đã hủy" tab was checked: contains only cancelled orders |
| SF-83 search by order code | PASS | partial, lower-case, padded input |
| SF-86 "Theo dõi đơn hàng" visibility | PASS | absent only for inventory-check and rejected orders |
| SF-87 no raw status codes | PASS | |
| SF-88 order detail | PASS | |
| SF-89 customer cancel | PASS | dialog + reasons; paid order shows simulated refund |
| SF-90 no cancel when processing/shipped/completed | PASS | |
| SF-91 other/unknown order | PASS | generic not-found, same message for both |
| SF-92 / SF-93 tracking steps | PASS | steps for processing/shipping/completed; none for pending/confirmed |
| SF-94 / SF-95 carrier info, COD payment separate | PASS | |
| SF-99 no review/return/complaint wording on home | PASS | home page only |
| AD-01 admin guard | PASS | `/admin/don-hang` → `/admin/dang-nhap?next=...`. (`/admin` itself redirects without `next`, harmless) |
| AD-02 / AD-03 / AD-04 admin login | PASS | 7 menu items, role badge, wrong password error, deactivated account refused |
| AD-05 / AD-39 / AD-29 staff permissions | PASS | Staff has no "Nhân viên & phân quyền" menu; `/admin/nhan-vien` → "Bạn không có quyền truy cập chức năng này"; products and categories view-only |
| AD-06 customer session cannot open admin | PASS | fresh context with customer only |
| AD-07 admin logout | PASS | |
| AD-11 no revenue on dashboard | PASS | only that sub-point; charts not inspected |
| AD-42 / AD-45 inventory adjust | PASS | set-quantity works; negative number and missing reason rejected |
| AD-46 inventory history | PASS | "Giao đơn hàng … -1 … 2200 → 2199 … bởi Hệ thống · Đơn SS…" |
| AD-54/58 start processing as Staff | PASS | history names the staff member |
| AD-62, AD-63/64, AD-65, AD-67 fulfilment | PASS | prepare → handover form ("không kết nối đơn vị vận chuyển thật"; carrier and tracking code required) → ship → COD delivered (collect-money checkbox required) |
| X-01 COD end to end | PASS | order placed, staff took it to completed, **on-hand dropped exactly once (2200 → 2199) at handover**; reservation 2 → 1; customer tracking showed the carrier/tracking code and **no staff name**; final state "Đã hoàn thành" with payment "Thanh toán thành công" |
| SF-03 mobile menu | BLOCKED | drawer opens and lists all categories; I could not complete navigation into a sub-category with my locator (my script limitation, not a product finding) |
| SF-77 + bug 0001 rejected-order path | BLOCKED | could not reach the engine's rejection through the UI: when stock is zeroed from another tab, the checkout/cart blocks the line ("Hết hàng… Hãy xóa chúng khỏi giỏ hàng") and the "Đặt hàng" button is not usable, so no order is ever submitted and the "cart emptied on reject" regression cannot be exercised. Evidence: `SF-77-rejected.png`. The cart staying intact in this scenario is **not** a PASS for bug 0001. Needs a test hook or a unit/integration test |

**Counts:** 75 passed / 0 failed / 2 blocked (rows above; some rows group several guide IDs).

## Not verified

SF-10/11 ("Xem thêm" pagination; categories have at most 5 products), SF-33/34 variants, SF-42, SF-44, SF-45 (cross-tab badge), SF-47, SF-60, SF-61, SF-71, SF-78, SF-79, SF-84, SF-85, SF-96 (hold expiry), SF-97 (simulation panel, only seen present), SF-98 (gallery returned 200 only, not inspected), AD-10, AD-12 (first card only), AD-20–AD-38 (categories, products incl. hide/price change), AD-40/41, AD-43/44, AD-47/48, AD-50–AD-53, AD-55–AD-57, AD-60/61, AD-66, AD-68, AD-70–AD-79 (staff and permissions), X-02–X-05, the dev-only gallery being absent in a production build (needs `next build` + `next start`; I only used the existing dev server), responsive checks beyond the home/list/product pages, accessibility, and any real backend (none exists).

## Findings and proposed bugs

No product defect was found, so I propose **no new bug tickets**. Documentation drift worth a ticket for the owning `app` agent or the PM: `frontend/documents/ui-test-guide.md` (1) SF-74 says Mock Payment redirects straight to the gateway, but tickets 0010/0011 and the app go via the order page and "Thanh toán ngay"; (2) SF-81 says ~14 seeded orders, the app and ticket 0013 have 15; (3) SF-05 lists `/hang-moi`, `/khuyen-mai`, `/flash-sale` as working pages though they are placeholders.

Process gap: the board has 18 tickets "Awaiting Owner" with no `use-case.md`/`test-cases.md`/`qa-report.md` under `docs/`, which the "no ticket closes without its docs" rule requires. The next QA pass needs the BA's test cases to produce a formal PASS.

## Run notes

- Test accounts used: the documented demo accounts (customer `minhanh@...`, admin, staff `thuha@...`) plus one self-registered throw-away customer; all in per-run browser storage only, nothing persisted anywhere.
- Mid-run script mistakes (wrong selectors, missing carrier field, cross-run state) produced transient FAILs that I re-ran and diagnosed as test-side before recording the results above; no result was upgraded to PASS without the corrected assertion passing. Weak checks are flagged "partial" above.
- Chromium was installed with Playwright into a scratch directory outside `../projects/*`. No product code, config, or lockfile was touched. No traces were recorded (no failures remained).
