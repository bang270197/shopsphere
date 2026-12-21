# Test cases — Bug 0006: `/admin/ton-kho` horizontal overflow on narrow screens

**Ticket:** [bugs/0006-admin-inventory-tabs-overflow-narrow.md](../../bugs/0006-admin-inventory-tabs-overflow-narrow.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
`/admin/ton-kho` and other admin pages at 320, 340, 360, 390 and 1366px; staff signed in.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | Regression | Staff signed in | 1. At 320, 340, 360px open `/admin/ton-kho` | Page `scrollWidth` = `clientWidth`; the tab row scrolls inside its own container or wraps; every tab reachable |
| TC-02 | P0 | No regression | Staff signed in | 1. At 390 and 1366px open `/admin/ton-kho` | No overflow; tabs look as before |
| TC-03 | P1 | Function | Staff signed in | 1. Switch through all tabs (mouse and keyboard) | Each tab works; `aria` state correct; inventory table, adjust and history still work |
| TC-04 | P1 | Sweep | Staff signed in | 1. At 320px open every admin page | No page-level horizontal overflow anywhere |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Staff credentials from `frontend/documents/ui-test-guide.md`.

## Out of scope
Admin redesign; storefront pages (bug 0004).
