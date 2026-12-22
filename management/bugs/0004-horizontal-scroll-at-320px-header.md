# Bug 0004: Page scrolls horizontally at 320px wide (site header)

**Status:** Done (Owner duyệt 2026-12-22)
**Priority:** Low
**Surfaces:** app
**Doc tier:** Light
**Opened:** 2026-12-20
**Reported by:** qa (QA-02 in docs/bug-0003-password-toggle-misaligned-use-eye-icon/qa-report.md); fix requested by Owner

## Context
At viewport width 320px the page scrolls horizontally by about 10px. It happens on the home page and `/dang-nhap` (so it is the shared header: nav / cart area in `SiteHeader.tsx` / `ShopChrome.tsx`), not on the password toggle. At 360px and above there is no overflow.

## Plan
- app: reproduce at 320px (and 340px), find the element that overflows (measure `scrollWidth` vs `clientWidth`, find the widest child), fix it without regressing 360px / 390px / desktop. Check every main layout (home, listing, product, cart, checkout, order, account, `/admin/...`) at 320px for horizontal scroll and fix any other overflow found in the shared chrome; report page-specific overflows that are not in shared chrome instead of widening scope.
- Add a regression test if feasible. Write `docs/bug-0004-horizontal-scroll-at-320px-header/impact-assessment-app.md` and an INDEX row.
- Out of scope: header redesign.

## Outcome
Fixed by the `app` agent (not yet QA-verified).
- Root cause: mobile header row needed ~22px more than the 296px content box at 320px (nav right edge 330px); account pages had a second cause (implicit `auto` grid column, 331px).
- Fix: below 360px the header row uses `px-2 gap-1`, nav `gap-0`, wordmark `text-lg` (`SiteHeader.tsx`, `Logo.tsx`); `grid-cols-1` on the account shell grid (`AccountShell.tsx`). 360px+ unchanged.
- Verified in Chromium: `scrollWidth == clientWidth` at 320/340/360/390/1366 on all storefront layouts (home, listing, product, cart, checkout, orders, account, auth, static) and admin pages except below. lint clean, 93 files / 1384 tests pass, `next build` green. Regression test: `SiteHeader.test.tsx`.
- Not fixed (page-specific, new ticket suggested): `/admin/ton-kho` overflows at 320/340/360px (scrollWidth 365; tab row `InventoryPage.tsx:44`).
- Docs: docs/bug-0004-horizontal-scroll-at-320px-header/impact-assessment-app.md

- Docs and QA (2026-12-20): [docs/bug-0004-horizontal-scroll-at-320px-header](../docs/bug-0004-horizontal-scroll-at-320px-header/) — test-cases (PM/BA), impact assessment (app), qa-report **PASS**.
