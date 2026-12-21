# Impact assessment — Category mega menu closes while the pointer moves into it (app)

**Ticket:** [bugs/0002-category-mega-menu-closes-on-hover.md](../../bugs/0002-category-mega-menu-closes-on-hover.md) · **Tier:** Light · **Date:** 2026-12-20
**Severity:** Medium · **Fix risk:** Low

## 1. The defect
- **Symptom:** hovering "Danh mục" opens the menu, but moving the pointer down toward the panel closes it, so links are very hard to reach.
- **Root cause:** `frontend/src/components/MegaMenu.tsx` closed immediately on `onMouseLeave` of the wrapper (`setOpen(false)`). The panel is `absolute inset-x-0 top-full` relative to the header, so it starts at y=145 while the button ends at y=139 (row padding `py-1.5` + border in `SiteHeader.tsx:80`). The 6px strip between them belongs to neither element, so the pointer "leaves" the wrapper and the menu closes before it reaches the panel.
- **Trigger conditions:** desktop mouse hover, any pointer path crossing the 6px gap (i.e. every normal path). Not triggered by click, keyboard, or touch.
- **Why tests didn't catch it:** jsdom has no layout and no hover tests existed for the menu → **test added:** `frontend/src/components/MegaMenu.hover.test.tsx` (3 tests).

```mermaid
sequenceDiagram
  participant U as Pointer
  participant W as MegaMenu wrapper
  U->>W: enter button (open)
  U->>W: move through 6px gap
  Note over W: BEFORE: mouseleave -> close immediately
  Note over W: AFTER: close scheduled 200ms; re-enter cancels it
  U->>W: reach panel (still open)
```

## 2. Impact of the bug (before the fix)
- **Who/what was affected:** desktop mouse users of the storefront header (all pages).
- **Data impact:** none.
- **Duration & scale:** since the menu was introduced; every hover use.
- **Workaround that existed:** click the button, or use the keyboard.

## 3. Impact of the fix
- **Files changed:** `frontend/src/components/MegaMenu.tsx` (close timer, `HOVER_CLOSE_DELAY_MS = 200`), new `frontend/src/components/MegaMenu.hover.test.tsx`.
- **Behavior visible to consumers:** hover-out closes after 200ms instead of instantly; Esc, focus-out and link click still close immediately; click toggle unchanged.
- **Contract touched?** no · **Other surfaces affected:** none · **Data / migration impact:** none

## 4. Regression risk
```mermaid
flowchart LR
  F[MegaMenu.tsx] --> H[SiteHeader desktop nav]
  F --> T[storefrontCatalog.test menu tests]
```
- **Areas that could break:** keyboard open/close, touch tap (emulated mouseenter + click), pending timer after unmount (cleared in effect cleanup).
- **Tests covering them:** `MegaMenu.hover.test.tsx` (3), `storefrontCatalog.test.tsx` menu tests; full suite 91 files / 1380 tests green.
- **Not covered:** real touch devices; no automated test of focus-out (behavior untouched).

## 5. Rollout & rollback
- **Deploy notes:** frontend only. **Rollback:** revert `MegaMenu.tsx` (the new test would then fail by design).
- **Post-fix checks:** in a real browser, hover the button, move to the first link: panel stays; move away: closes (verified with Playwright on Chrome 1440x900).

## 6. Follow-ups
- One unrelated `unload` test failed once in a full run (1 of 1380) and passed on two reruns; looks flaky, not touched here.
