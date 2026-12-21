# QA report: Bug 0006, `/admin/ton-kho` scrolls horizontally on narrow screens

**Ticket:** [bugs/0006-admin-inventory-tabs-overflow-narrow.md](../../bugs/0006-admin-inventory-tabs-overflow-narrow.md) · [test-cases](test-cases.md) · [impact-assessment-app](impact-assessment-app.md)
**Verdict:** PASS
**Date:** 2026-12-20
**Environment:** Windows 11, Playwright 1.66.1 (Chromium), existing dev server `http://localhost:3000` (left running). Fresh context per width and role. Staff `thuha@shopsphere.vn` (view-only inventory) for TC-01, TC-02, TC-04; Admin `admin@shopsphere.vn` for TC-03 (adjust and history need `inventory.adjust`). Credentials from `frontend/documents/ui-test-guide.md`. Scratch workspace deleted afterwards.

## Results

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | `ton-kho-measurements.json`, `TC-01-ton-kho-320/340/360.png` | `scrollWidth` = `clientWidth` at 320, 340, 360. The tablist has `overflow-x: auto`; its content is 353px in a box of 296/316/336px, so it scrolls inside itself. First tab fully visible at scrollLeft 0; after scrolling the tablist to the end the last tab ("Hàng đang giữ chỗ (13)", 193px) is fully inside the container. Both tabs reachable. |
| TC-02 | PASS | `ton-kho-measurements.json`, `TC-02-ton-kho-390.png`, `TC-02-ton-kho-1366.png` | 390 and 1366: 390/390 and 1366/1366; tablist content equals its box (366/366, 1078/1078), so no inner scrolling; tabs unchanged (156px and 193px wide). |
| TC-03 | PASS | `TC-03-results.json`, `TC-03-320-*.png`, `TC-03-1366-*.png` | At 320 and 1366: click each tab, `aria-selected` flips correctly and exclusively, URL `?tab=giu-cho` set/cleared, holds list renders (13 items, 5 orders). Keyboard: Tab moves focus to the second tab, Enter activates it; Shift+Tab then Enter returns to the first; both states correct. Inventory table renders (38 rows), "Điều chỉnh" dialog and history drawer open with correct SKU data and no page overflow (320/320). 0 console errors. |
| TC-04 | PASS | `TC-04-sweep-320.json` | At 320, as Admin and as Staff: `/admin`, `san-pham`, `san-pham/moi`, `danh-muc`, `don-hang`, `xu-ly-giao-hang`, `nhan-vien`, `ton-kho`, `ton-kho?tab=giu-cho`, plus two product details, two order details and two staff details (Admin): 28 measurements, all 320/320. |
| QA-01 | PASS | `TC-01-ton-kho-320.png`, `TC-03-320-holds-tab.png` | Selected-tab underline remains visible at 320 inside the scrolling container (the `overflow-x-auto` y-clipping risk named in the impact assessment did not show). |

## Failures
None.

## Doc drift
- TC-03 says "keyboard". The tabs are `<a role="tab">` links: Tab and Enter work; ArrowLeft/ArrowRight do not move between tabs (the WAI-ARIA tab pattern is not implemented). Pre-existing and not part of this fix; flagged for a possible follow-up.
- The impact assessment says admin detail pages were not swept; QA swept them (all clean).

## Not verified
Focus-ring clipping at the edges of the scrolling tablist (not measured), touch swipe on a real device, browsers other than Chromium, widths below 320.

**Counts:** 5 passed / 0 failed / 0 blocked
