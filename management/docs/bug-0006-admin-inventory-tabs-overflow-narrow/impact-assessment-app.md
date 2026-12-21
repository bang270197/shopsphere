# Impact assessment — `/admin/ton-kho` scrolls horizontally on narrow screens (tab row) (app)

**Ticket:** [bugs/0006-admin-inventory-tabs-overflow-narrow.md](../../bugs/0006-admin-inventory-tabs-overflow-narrow.md) · **Tier:** Light · **Date:** 2026-12-20
**Severity:** Low · **Fix risk:** Low

## 1. The defect
- **Symptom:** at 320, 340 and 360px the whole `/admin/ton-kho` page (both tabs) scrolled sideways: `scrollWidth` 365 vs `clientWidth` 320/340/360.
- **Root cause:** the tab row (`role="tablist"`, `frontend/src/features/admin/inventory/InventoryPage.tsx`, `Tabs`) is a `flex` row of `whitespace-nowrap` links with 16px padding each. Its content is 353px wide (the "Hàng đang giữ chỗ (N)" label), but the row had no `overflow-x-auto`, so the overflow was visible and extended the document's scrollable area to 365px.
- **Trigger conditions:** viewport narrower than ~366px. 390px and desktop never overflowed.
- **Why tests didn't catch it:** jsdom has no layout. **Test added** (pins the classes only; real measurement is the browser run below).

```mermaid
sequenceDiagram
  participant U as User @320px
  participant T as Tab row (tablist)
  U->>T: open /admin/ton-kho
  Note over T: BEFORE: content 353px in a 296px box, overflow visible, document scrollWidth 365
  T-->>U: page scrolls sideways
  Note over T: AFTER: overflow-x-auto, tabs shrink-0, the row scrolls inside itself, document scrollWidth 320
  T-->>U: only the tab row can scroll
```

## 2. Impact of the bug (before the fix)
- **Who/what was affected:** staff on phones under 366px wide using inventory. Other admin pages were fine.
- **Data impact:** none. **Duration & scale:** since the tab row shipped; cosmetic.
- **Workaround that existed:** rotate or widen the window.

## 3. Impact of the fix (what it changes)
- **Files changed:** `frontend/src/features/admin/inventory/InventoryPage.tsx` (tablist gets `overflow-x-auto`; each tab gets `shrink-0`), `frontend/src/features/admin/inventory/InventoryPage.test.tsx` (+1 test).
- **Behavior visible to consumers:** only under ~366px: the tab row can be swiped sideways inside its own box instead of the page. At 390px and above nothing changes. Tab markup, `role`/`aria-selected`, links and keyboard behavior are untouched.
- **Contract touched?** no · **Other surfaces affected:** none · **Data / migration impact:** none.

## 4. Regression risk
```mermaid
flowchart LR
  F[Tabs: overflow-x-auto + shrink-0] --> A[/admin/ton-kho tab row]
  F --> B[Focus ring on tab links clipped by overflow container?]
```
- **Areas that could break:** `overflow-x-auto` also clips on the y axis, so the selected tab's `-mb-px` underline and any focus outline at the edge could be trimmed by 1px; the 4px underline is inside the box and was checked as visible in the render.
- **Tests covering them:** `InventoryPage.test.tsx` 1 new test; full suite 93 files / 1385 tests green; `npm run lint` clean; `npm run build` green.
- **Browser check (Playwright, Chromium, dev server :3000, signed in as admin), `documentElement.scrollWidth` / `clientWidth`:** BEFORE: `/admin/ton-kho` and `?tab=holds` 365/320, 365/340, 365/360 (OVER), equal at 390 and 1366. AFTER: equal at 320, 340, 360, 390 and 1366 (tablist content 353 in 296/316/336 boxes scrolls internally). Sweep AFTER, all equal at 320/340/360/390/1366: `/admin`, `san-pham`, `san-pham/moi`, `danh-muc`, `ton-kho`, `ton-kho?tab=holds`, `don-hang`, `xu-ly-giao-hang`, `nhan-vien` (45 of 45 combinations OK). No other admin page overflowed, so no further changes were needed.
- **Not covered:** no screenshot review, real devices not tested, keyboard tab traversal not re-driven in a browser (markup unchanged); detail/order-code pages (`/admin/don-hang/<code>`, `san-pham/<id>`) not measured.

## 5. Rollout & rollback
- **Deploy notes:** none (CSS classes only). **Rollback:** remove `overflow-x-auto` and `shrink-0` from `Tabs` and delete the new test.
- **Post-fix checks:** open `/admin/ton-kho` at 320px; no page scrollbar, tab row swipes.

## 6. Follow-ups
- Admin detail pages were not part of the sweep; measure them if a QA pass flags one.
