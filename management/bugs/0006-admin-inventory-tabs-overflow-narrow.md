# Bug 0006: `/admin/ton-kho` scrolls horizontally on narrow screens (tab row)

**Status:** Done (Owner duyệt 2026-12-22)
**Priority:** Low
**Surfaces:** app
**Doc tier:** Light
**Opened:** 2026-12-20
**Reported by:** app agent (bug 0004 report); within the Owner's request to fix horizontal-scroll problems

## Context
After bug 0004, `/admin/ton-kho` still overflows at 320, 340 and 360px (`scrollWidth` 365). The tab row in `features/admin/inventory/InventoryPage.tsx` (~line 44) uses `whitespace-nowrap` / `shrink-0` without an `overflow-x-auto` or `min-w-0` container.

## Plan
- app: make the tab row scroll inside its own container (or wrap) so the page itself never scrolls horizontally at 320–390px and desktop; keep tab keyboard and `aria` behaviour. Re-measure all admin pages at 320/360/390 and fix any other overflow in the admin shell.
- Regression test if feasible. Write `docs/bug-0006-admin-inventory-tabs-overflow-narrow/impact-assessment-app.md` and an INDEX row.
- Out of scope: admin redesign.

## Outcome
Fixed by the app agent, 2026-12-20. Cause: the `Tabs` tablist in `InventoryPage.tsx` had 353px of nowrap content in a 296px box with visible overflow, so the document grew to 365px. Fix: `overflow-x-auto` on the tablist and `shrink-0` on each tab, so only the tab row scrolls. Files: `frontend/src/features/admin/inventory/InventoryPage.tsx`, `InventoryPage.test.tsx` (+1 test).
- Evidence: `npm run lint` clean; `npm test` 93 files / 1385 tests passed; `npm run build` green.
- Browser (Playwright, admin signed in, `scrollWidth` vs `clientWidth`): before, `/admin/ton-kho` and `?tab=holds` were 365/320, 365/340, 365/360. After, all 9 admin routes x 320/340/360/390/1366 = 45 of 45 equal. No other admin page overflowed.
- Docs: [impact-assessment-app](../docs/bug-0006-admin-inventory-tabs-overflow-narrow/impact-assessment-app.md). Awaiting qa.
- Docs and QA (2026-12-20): [docs/bug-0006-admin-inventory-tabs-overflow-narrow](../docs/bug-0006-admin-inventory-tabs-overflow-narrow/) — test-cases (PM/BA), impact assessment (app), qa-report **PASS**.
