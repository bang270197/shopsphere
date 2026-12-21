# Test cases — Bug 0004: page scrolls horizontally at 320px

**Ticket:** [bugs/0004-horizontal-scroll-at-320px-header.md](../../bugs/0004-horizontal-scroll-at-320px-header.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
No horizontal page scroll (`document.documentElement.scrollWidth <= clientWidth`) at 320, 340, 360, 390 and 1366px on storefront and admin pages. Fix per app: header/logo sizing below 360px and the account grid `grid-cols-1`.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | Regression | Signed out | 1. At 320px open home, a category, a product, search (with and without results), cart, `/dang-nhap`, `/dang-ky`, a help page, a 404 | `scrollWidth` = `clientWidth` on each; header (drawer, logo, account, cart) fully visible and tappable |
| TC-02 | P0 | Regression | Signed in (demo) | 1. At 320px open `/tai-khoan`, `/tai-khoan/cap-nhat`, `/tai-khoan/dia-chi`, `/don-hang`, an order detail and its tracking page, `/thanh-toan` | No horizontal overflow; the four account tabs usable |
| TC-03 | P0 | Regression | Staff signed in | 1. At 320px open `/admin` and the admin pages (san-pham, danh-muc, don-hang, xu-ly-giao-hang, nhan-vien) | No horizontal overflow |
| TC-04 | P1 | No regression | Any | 1. Repeat TC-01 at 340, 360, 390 and 1366 | No overflow; header layout at 360+ unchanged |
| TC-05 | P1 | Visual | 320px | 1. Screenshot the header and footer | Smaller logo wordmark still readable; nothing clipped or overlapping |
| TC-06 | P2 | Legibility | 320px | 1. Open the mobile drawer and the cart popover | Usable, no clipped controls |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Demo user (`minhanh@example.vn` / `matkhau123`); staff credentials from `frontend/documents/ui-test-guide.md`.

## Out of scope
`/admin/ton-kho` (bug 0006).
