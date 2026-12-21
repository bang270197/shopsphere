# Test cases — Bug 0002: category mega menu closes while the pointer moves into it

**Ticket:** [bugs/0002-category-mega-menu-closes-on-hover.md](../../bugs/0002-category-mega-menu-closes-on-hover.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
Desktop header "Danh mục" mega menu (`MegaMenu.tsx`, `SiteHeader.tsx`). Root cause per app: a ~6px strip between the button and the panel belonged to neither; the menu closed immediately on `mouseleave`. Fix: 200 ms close delay. Browser (Playwright, real mouse moves), dev server, viewport 1440×900 and 1024×768.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | Regression | Desktop, home page | 1. Hover "Danh mục" 2. Move the pointer slowly (≥10 steps, ~1 s) straight down into the panel and onto the first link | Menu stays open the whole way; first link is hovered |
| TC-02 | P0 | Regression | As TC-01 | 1. Hover the button 2. Move quickly (1–2 steps) into the panel | Menu stays open |
| TC-03 | P0 | Regression | Menu open | 1. Move across several category items and sub-links inside the panel 2. Click a link | Menu stays open while moving; the click navigates to that category and the menu closes |
| TC-04 | P0 | Regression | Menu open | 1. Move the pointer well outside the button and panel and wait ≥ 500 ms | Menu closes |
| TC-05 | P1 | Regression | Menu open | 1. Leave the panel, come back within ~100 ms | Menu stays open (no flicker) |
| TC-06 | P1 | Keep behaviour | Menu open | 1. Press Esc | Menu closes immediately |
| TC-07 | P1 | Keep behaviour | Keyboard only | 1. Tab to "Danh mục" 2. Open with Enter/Space 3. Tab through links 4. Tab out | Menu opens, links reachable, menu closes when focus leaves |
| TC-08 | P1 | Keep behaviour | Menu closed | 1. Click the button | Click toggles the menu open/closed as before |
| TC-09 | P2 | Regression | Viewport 1024×768 | 1. Repeat TC-01 | Same result |
| TC-10 | P2 | Keep behaviour | Mobile 390px | 1. Open the hamburger drawer and a sub-category | Mobile drawer unaffected |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Public storefront, no sign-in needed.

## Out of scope
Menu redesign, touch devices.
