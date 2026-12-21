# Bug Tracker

**Lanes:** `Open` = PM/agents can act now · `Awaiting Owner` = fixed, needs the Owner's commit / deploy / verify · `Closed`.

> Bugs use the same file-per-item shape as the backlog (`bugs/NNNN-slug.md`). Derive the next ID from the folder (`ls bugs/ | grep -E '^[0-9]{4}' | sort | tail -1`), not from this file.

## Open — needs work

| ID | Title | Priority | Status | Agents |
|----|-------|----------|--------|--------|

## Awaiting Owner — commit / deploy / verify

| ID | Title | Waiting on | Detail |
|----|-------|-----------|--------|
| [0001](0001-cart-emptied-when-order-rejected.md) | Cart is emptied even when the order is rejected for lack of stock | Owner's visual review, then commit | Fixed; lint, 445 tests, build green |
| [0002](0002-category-mega-menu-closes-on-hover.md) | Category mega menu closes while moving the pointer into it | Owner's commit (visual review OK 2026-12-20) | Fixed; qa PASS 14/0/0; lint, 1380 tests, build green |
| [0003](0003-password-toggle-misaligned-use-eye-icon.md) | Password show/hide control misaligned; eye icon | Owner's commit (visual review OK 2026-12-20) | Fixed; qa PASS 13/0/0; lint, 1383 tests, build green |
| [0004](0004-horizontal-scroll-at-320px-header.md) | Page scrolls horizontally at 320px (header) | Owner's visual review, then commit | Fixed; qa PASS 8/1/0 (the 1 is QA-03 at 300px, out of scope); lint, 1384 tests, build green |
| [0005](0005-rootlayout-error-in-dev-overlay.md) | Error at RootLayout (layout.tsx 32:7) in dev overlay | Owner's visual review, then commit | Fixed (extension-injected hydration mismatch); qa PASS 6/0/0; Owner to confirm the badge is gone in the normal browser profile |
| [0006](0006-admin-inventory-tabs-overflow-narrow.md) | /admin/ton-kho scrolls horizontally on narrow screens | Owner's visual review, then commit | Fixed; qa PASS 5/0/0; lint, 1385 tests, build green |

## Closed

*(none yet)*
