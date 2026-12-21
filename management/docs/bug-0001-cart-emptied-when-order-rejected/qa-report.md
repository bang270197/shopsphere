# QA report — Bug 0001 cart emptied even when the order is rejected for lack of stock

**Ticket:** [bugs/0001-cart-emptied-when-order-rejected.md](../../bugs/0001-cart-emptied-when-order-rejected.md) · [impact-assessment-app](impact-assessment-app.md) · [test-cases](test-cases.md)
**Verdict:** PASS
**Date:** 2026-12-20
**Environment:** local only. Dev server `http://localhost:3000` (`next dev`, already running; untouched), mock adapter. Playwright Chromium headless 1366x900 from a scratch workspace; a FRESH browser context (clean localStorage, so every order carries the `cartCleared` flag) per scenario. Shortage injected with `page.evaluate` writing `db.shipped["p004"]` immediately after the click on "Đặt hàng" (inside the 1.5 s inventory-check window).

## Results — BA test cases (TC)

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | [qa-evidence/TC-01.png](qa-evidence/TC-01.png) | cart localStorage before=[{"productId":"p004","quantity":2},{"productId":"p009","quantity":1}] afterRejected=[{"productId":"p004","quantity":2},{"productId":"p009","quantity":1}] afterCartPage=[{"productId":"p004","quantity":2},{"productId":"p009","quantity":1}]; both products listed on /gio-hang=true; A flagged "Hết hàng"(stock now injected short)=true |
| TC-02 | PASS | [qa-evidence/TC-02.png](qa-evidence/TC-02.png) | order SS202612200003; cart after: [] |
| TC-03 | PASS | [qa-evidence/TC-03.png](qa-evidence/TC-03.png) | cart after Mock Payment order accepted (pending payment): [] |
| TC-04 | PASS | [qa-evidence/TC-04.png](qa-evidence/TC-04.png) | product C (p009) after order-page reload + 2nd tab: [{"productId":"p009","quantity":1}] |
| TC-05 | PASS | [qa-evidence/TC-05.png](qa-evidence/TC-05.png) | A x3 ordered, A x1 re-added, order page reloaded: cart=[{"productId":"p009","quantity":1}] |
| TC-06 | PASS | [qa-evidence/TC-06c-rejected-never-accepted.png](qa-evidence/TC-06c-rejected-never-accepted.png) | TC-06a-cancelled: accepted Mock order then customer cancelled: cart [] (lines were consumed at acceptance, cancel does not restore - consistent with rule) \|\| TC-06b-expired: accepted Mock order then expired: cart [] \|\| TC-06c-rejected-never-accepted: after reload, second tab, orders list: cart=[{"productId":"p004","quantity":1},{"productId":"p009","quantity":1}] |
| TC-07 | PASS | [qa-evidence/TC-07.png](qa-evidence/TC-07.png) | second order SS202612200004 placed OK; cart after=[]; first order SS202612200003 still shows confirmed=true; cart after revisiting first order=[] |

## Results — QA's own cases (QA)

| ID | Status | Evidence | Notes |
|---|---|---|---|
| QA-01 | PASS | [qa-evidence/QA-01.png](qa-evidence/QA-01.png) | A x3 ordered, cart edited to A x4 inside the check window, after acceptance cart=[{"productId":"p009","quantity":1}] (expected only the 3 ordered units removed) |

**Counts:** 8 passed / 0 failed / 0 blocked (TC + QA combined; TC only: 7 / 0 / 0)

## Failures

None.

## Doc drift (behaviour matches the ticket intent, wording/shape differs from the test case)

None. (TC-01: after the injection product A is flagged "Hết hàng" on `/gio-hang` because its stock is now genuinely short; the lines A×2 and B×1 are still listed and `shopsphere.cart` in localStorage is byte-identical before and after.)

## Not verified

- Duplicate orders during the ~1.5 s check and closing the tab inside that window (declared out of scope in the test cases).
- Profiles holding orders created before the fix (no `cartCleared` flag): not tested, fresh profiles only, as instructed.
- Console errors were not collected in this run (sampled in 0010 QA-02: none).

## Notes

- Reproduction of the original bug (cart emptied on a rejected order) no longer occurs: TC-01 and QA-extra TC-06c (reload, second tab, order list) leave the cart intact.
- QA-01 (extra): A×3 ordered, customer edits the cart to A×4 inside the check window, after acceptance A×1 remains (only the ordered quantity is removed).
