# Bug 0002: Category mega menu closes while the pointer moves from the button into the menu

**Status:** Done (Owner duyệt 2026-12-22)
**Priority:** Medium
**Surfaces:** app
**Doc tier:** Light
**Opened:** 2026-12-20
**Reported by:** Owner

## Context
Owner report: on desktop, hovering the "Danh mục" button opens the menu, but moving the pointer toward the menu makes it disappear, so the menu is very hard to reach. Likely cause (to confirm, not assumed): a gap between the trigger and the panel, or an immediate close on `mouseleave` without a grace delay (`components/MegaMenu.tsx`, `SiteHeader.tsx`).
**Auto-persisted:** Yes — 1 surface / correction / no call / internal.

## Plan
- app: reproduce in the browser, find the cause, fix so the pointer can travel from the button into the panel (and between items) without the menu closing: remove any dead gap or add a short close delay / hover-intent, keep keyboard (focus, Esc) and touch behaviour working, keep the menu closing when the pointer really leaves.
- Add a regression test where feasible. Write `docs/bug-0002-category-mega-menu-closes-on-hover/impact-assessment-app.md`.
- Out of scope: redesign of the menu, mobile drawer.

## Outcome
- **Root cause (confirmed in Chrome via Playwright):** 6px dead gap (button bottom y=139, panel top y=145) plus immediate close on `mouseleave`.
- **Fix:** 200ms close delay cancelled on re-enter (`HOVER_CLOSE_DELAY_MS`); Esc, focus-out and link click still close immediately.
- **Files:** `frontend/src/components/MegaMenu.tsx`, new `frontend/src/components/MegaMenu.hover.test.tsx`; docs `docs/bug-0002-category-mega-menu-closes-on-hover/impact-assessment-app.md`, `docs/INDEX.md`.
- **Verified:** lint clean; `npm test` 91 files / 1380 tests pass (1 unrelated unload test flaked once, then 2 green reruns); `npm run build` green; browser repro before: closed at y=139.9, after: stays open to the link and closes after leaving.
