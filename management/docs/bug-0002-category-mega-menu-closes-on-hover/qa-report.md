# QA report — Bug 0002: category mega menu closes while the pointer moves into it

**Ticket:** [bugs/0002-category-mega-menu-closes-on-hover.md](../../bugs/0002-category-mega-menu-closes-on-hover.md) · **Test cases:** [test-cases.md](test-cases.md) · [impact-assessment-app.md](impact-assessment-app.md)
**Verdict:** PASS
**Date:** 2026-12-20
**Environment:** Playwright (Chromium, headless) from a scratch workspace outside `projects/`; the already-running Next.js dev server at http://localhost:3000 (not started or stopped by QA). A new browser context per scenario. Real mouse moves (`page.mouse.move`), state sampled between steps by `#mega-menu-panel` visibility.

## Results

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | qa-evidence/TC-01-slow-1440.png | 1440x900. 20 steps over ~1.2 s from button centre to first link: panel visible after every step, first link `:hover`. Button bottom y=139, panel top y=145 (gap still exists; the grace delay covers it). |
| TC-02 | PASS | qa-evidence/TC-02-fast-1440.png | 1-step and 2-step jumps into the panel: open immediately and 400 ms later. |
| TC-03 | PASS | qa-evidence/TC-03-before-click.png, TC-03-after-click.png | 36 links in panel; moved across 6 top-level and sub-links (8 steps each), open throughout and 500 ms after. Click on a sub-link navigated to `/danh-muc/dien-thoai-may-tinh-bang?nhom=dien-thoai`; menu hidden afterwards. |
| TC-04 | PASS | qa-evidence/TC-04-closed.png | Pointer moved well away (from the button, and separately from a panel link): closed within 550/600 ms. |
| TC-05 | PASS | qa-evidence/TC-05-reenter.png | Left the panel and came back after 50, 100 and 150 ms: stays open (`aria-expanded=true`). |
| TC-06 | PASS | qa-evidence/TC-06-esc.png | Esc closes within 30 ms; stays closed 500 ms later although the pointer is still on the button. |
| TC-07 | PASS | qa-evidence/TC-07-kbd-links.png, TC-07-space.png | Focus on button; Enter opens; Tab reaches first category link, menu stays open; after 34 Tabs focus leaves and the menu closes; Space opens too. |
| TC-08 | PASS | qa-evidence/TC-08-click.png | Keyboard Enter toggles open/closed. With a mouse: hover opens, click 1 closes, click 2 reopens (unchanged toggle semantics; see doc drift). |
| TC-09 | PASS | qa-evidence/TC-09-slow-1024.png | 1024x768, same as TC-01: all 20 steps open, link hovered. |
| TC-10 | PASS | qa-evidence/TC-10-drawer-open.png, TC-10-drawer-sub.png | 390px touch context: hamburger "Mở menu danh mục" opens the dialog drawer, tapping "Điện thoại & máy tính bảng" expands 4 sub-links, no horizontal overflow, no page errors. |
| QA-01 | PASS | qa-evidence/TC-02-fast-1024.png | 1024x768, fast 1- and 2-step moves into the panel: stays open. |
| QA-02 | PASS | qa-evidence/QA-02-diagonal.png | 1440, 25-step diagonal path to the farthest top-level link ("Sách & văn phòng phẩm"): open all the way, link hovered. |
| QA-03 | PASS (info) | none | Dwelling in the 6 px gap: 120 ms still open; 400 ms closed (grace expires as designed). |
| QA-04 | PASS | none | 15 rapid in/out cycles over the button: ends closed, no console/page errors. |

**Counts:** 14 passed / 0 failed / 0 blocked (10 TC + 4 QA).

## Not verified
- Real touch devices (only Chromium touch emulation); Firefox/Safari.
- Behaviour on production builds (dev server only).

## Doc drift (not failures)
- TC-08 "click toggles the menu as before": with a real mouse the pointer hovers first (opens), so the first click closes it and the second reopens. Same underlying toggle; wording in test-cases.md could mention hover-then-click.
- TC-01/TC-02: the 6 px visual gap still exists (button bottom 139, panel top 145); the fix is the 200 ms grace delay, as the ticket outcome states, not removal of the gap.
