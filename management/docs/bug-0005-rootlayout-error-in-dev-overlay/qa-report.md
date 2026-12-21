# QA report: Bug 0005, RootLayout hydration error in the dev overlay

**Ticket:** [bugs/0005-rootlayout-error-in-dev-overlay.md](../../bugs/0005-rootlayout-error-in-dev-overlay.md) · [test-cases](test-cases.md) · [impact-assessment-app](impact-assessment-app.md)
**Verdict:** PASS
**Date:** 2026-12-20
**Environment:** Windows 11, Playwright 1.66.1 (Chromium, clean profile), existing dev server `http://localhost:3000` (Next.js 16.5.1, left running). Extension simulated by a Playwright init script that sets `data-test-ext="1"` on `<html>` and `<body>` (and re-applies it via MutationObserver) before hydration; the page confirmed both attributes present (`attr=1/1`). TC-04 and QA-01 ran on a scratch copy of the frontend on port 3100 (source copied, `node_modules` copied, a client component added; the product tree was not edited). Scratch copy and server were removed afterwards. Overlay check: text of every `nextjs-portal` shadow root plus screenshots, plus console `error`/`warning` and `pageerror`.

## Results

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | `results-tc01.json`, `TC-01-clean-1..6.png` | Clean context, 1366px: `/`, a category, a product, `/gio-hang`, `/dang-nhap`, `/admin/dang-nhap`: 0 console errors/warnings, no dialog, the dev indicator shows no issue (only the plain "N" badge). Unknown URL: only the expected `Failed to load resource ... 404` line. |
| TC-02 | PASS | `results-tc02.json`, `TC-02-ext-*.png` | With the attribute injected on `<html>` and `<body>`: `/`, `/gio-hang`, `/dang-nhap`, `/admin/dang-nhap` at 1366 and `/`, `/gio-hang` at 390: 0 console messages, 0 page errors, no overlay; pages render and work. |
| TC-03 | PASS | `src/app/layout.tsx` lines 33-34; repo-wide grep | `suppressHydrationWarning` appears only on `<html>` (line 33) and `<body>` (line 34) in non-test source; `<ShopChrome>` and its children carry none. |
| TC-04 | PASS | `TC-04-scratch-child-mismatch-noext.json/.png`, `TC-04-scratch-child-mismatch-ext.json/.png` | Scratch copy keeps the fix and adds a client child printing `typeof window` (server "server-text", client "client-text"). Both without and with the injected attribute the overlay reports "Hydration failed because the server rendered text didn't match the client" (1/1 issue). So suppression is not global. |
| TC-05 | PASS | `TC-05-walk.json`, `TC-05-cart.png`, `TC-05-checkout.png`, `TC-05-order.png`, `TC-05-account.png` | Demo user: login, home, product, add to cart, `/gio-hang`, `/thanh-toan`, place order (`SS202612200003`), `/don-hang`, `/tai-khoan`: 0 console errors/warnings, overlay clean. Fonts: body "Be Vietnam Pro", headings "Bricolage Grotesque", both loaded, font variable classes on `<html>`. |
| QA-01 | PASS | `QA-01-positive-control-no-suppress-ext.json/.png`, `QA-01b-no-suppress-noext.json` | Positive control: in the scratch copy with `suppressHydrationWarning` removed, the same init script reproduces the bug (overlay "A tree hydrated but some attributes of the server rendered HTML didn't match the client properties", 1 console error). Without the init script and without suppression: clean. So the simulation is valid and the fix is what removes the error. |

## Failures
None.

## Doc drift
None. The test-cases wording ("no overlay badge") matches observation: the dev "N" indicator is always present; what is absent is the issue count/dialog.

## Not verified
A real extension in a real profile (out of scope, Owner confirms); production build (overlay is dev-only); Firefox/Safari; Next.js 16 overlay selectors are not a stable API, so detection relied on shadow-root text, console, and screenshots together.

**Counts:** 6 passed / 0 failed / 0 blocked
