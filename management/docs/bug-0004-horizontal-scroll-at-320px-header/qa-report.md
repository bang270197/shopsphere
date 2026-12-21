# QA report: Bug 0004, page scrolls horizontally at 320px (site header)

**Ticket:** [bugs/0004-horizontal-scroll-at-320px-header.md](../../bugs/0004-horizontal-scroll-at-320px-header.md) · [test-cases](test-cases.md) · [impact-assessment-app](impact-assessment-app.md)
**Verdict:** PASS
**Date:** 2026-12-20
**Environment:** Windows 11, Playwright 1.66.1 (Chromium), existing dev server `http://localhost:3000` (`next dev`, left running, not restarted). Scratch workspace outside `projects/`, deleted afterwards. Fresh browser context per width/role. Accounts from `frontend/documents/ui-test-guide.md` (demo customer, staff `thuha@`). Metric: `document.documentElement.scrollWidth` vs `clientWidth` after `networkidle`.

## Results

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | `qa-evidence/measurements.json` (set `public`) | 12 signed-out pages (home, category, product, search with and without results, cart, `/dang-nhap`, `/dang-ky`, help page, `/ve-chung-toi`, `/khuyen-mai`, 404) at 320: `scrollWidth` = `clientWidth` = 320 on all. Header controls inside the viewport (`header-rects-320.json`: drawer 8-52, logo 56-202, account 216-264, cart 264-312; all 44px+ tall). |
| TC-02 | PASS | `measurements.json` (set `customer`), `b4b.json`, `TC-02-account-tabs-320.png`, `TC-02-tracking-320.png`, `TC-02-checkout-320.png` | `/tai-khoan`, `/cap-nhat`, `/dia-chi`, `/don-hang`, order detail `SS202612200002`, tracking page of `SS202612200001`, `/thanh-toan` (with one item in cart): 320/320. Four account tabs each 63x44px, between x=28 and x=292, all clickable. Precondition notes below. |
| TC-03 | PASS | `measurements.json` (set `staff`) | Staff `thuha@`: `/admin`, `san-pham`, `san-pham/moi`, `danh-muc`, `don-hang`, `xu-ly-giao-hang`, `nhan-vien` at 320 (and 340/360/390/1366): no overflow. |
| TC-04 | PASS | `measurements.json` (130 measurements, 0 overflow) | All sets at 320, 340, 360, 390, 1366: `scrollWidth` = `clientWidth`. At 359/360/390/1366 the logo wordmark is 20px and row padding 12px (1366: 32px), identical, so the below-360 rules do not leak upward (`QA-01-logo-size-by-width.json`). No pre-fix baseline was captured by QA, so "unchanged" is shown by consistency across 359 to 1366. |
| TC-05 | PASS | `TC-05-header-320.png`, `TC-05-footer-320.png` | Wordmark "ShopSphere" readable, logo 146px wide (font 18px), nothing clipped or overlapping. Footer logo and text fine. The round "N" in the footer corner is the Next.js dev indicator, not the app. |
| TC-06 | PASS | `TC-06-drawer-320.png`, `TC-06-cart-popover-320.png`, `TC-06-after-add-320.png` | Drawer: all rows 68-266px wide inside the 282px panel, close button visible, page 320/320. There is no cart popover (see doc drift); the add-to-cart toast "Đã thêm vào giỏ hàng / Xem giỏ hàng" is fully inside the viewport with no clipped controls. |
| QA-01 | PASS | `QA-01-logo-size-by-width.json` | Logo font and row padding by width: 320 = 18px / 8px; 359, 360, 390 = 20px / 12px; 1366 = 20px / 32px. |
| QA-02 | PASS | `QA-02-extra-widths.json` | Extra widths 310, 315, 325, 330, 335, 345, 358, 359 on `/`, `/dang-nhap`, `/gio-hang`: no overflow. |
| QA-03 | FAIL | `QA-02-extra-widths.json` | Below the supported range: at 300px `/`, `/dang-nhap`, `/gio-hang` have `scrollWidth` 302 vs 300. Informational, outside the ticket scope (min 320). Does not affect the verdict. |

## Failures
- **QA-03 (informational only).** Steps: viewport 300x700, open `/`. Expected: no horizontal scroll. Actual: `scrollWidth` 302, `clientWidth` 300. 310 and 315 are clean, so the header fits down to somewhere between 300 and 310px.

## Doc drift
- TC-06 says "cart popover". The app has no cart popover: the header cart is a link to `/gio-hang`; adding an item shows a toast. QA tested the toast.
- Impact assessment says "below 360px". The rules use `max-[359px]`; at exactly 359px the pre-fix sizes still apply (logo 20px, padding 12px). Harmless: 359px does not overflow.
- TC-02 lists "an order detail and its tracking page" and `/thanh-toan`. Tracking is only available for some orders (`SS202612200002` redirects to its detail page; `SS202612200001` has a tracking page) and `/thanh-toan` redirects to `/gio-hang` with an empty cart. QA used a trackable order and added an item first.

## Not verified
Real devices and real touch input; browsers other than Chromium; pre-fix baseline measurement by QA (taken from the impact assessment); 300px and below.

**Counts:** 8 passed / 1 failed / 0 blocked (the failure is QA-03, informational).
