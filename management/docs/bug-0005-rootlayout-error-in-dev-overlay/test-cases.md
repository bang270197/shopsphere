# Test cases — Bug 0005: error at RootLayout (layout.tsx 32:7) in the dev overlay

**Ticket:** [bugs/0005-rootlayout-error-in-dev-overlay.md](../../bugs/0005-rootlayout-error-in-dev-overlay.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
Hydration mismatch on `<html>`/`<body>` caused by attributes injected before hydration (browser extensions). Fix: `suppressHydrationWarning` on `<html>` and `<body>` only. Dev server, Playwright Chromium.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | Clean profile | Fresh context, no init script | 1. Open `/`, a category, a product, `/gio-hang`, `/dang-nhap`, `/admin/dang-nhap`; watch console and the Next.js dev overlay/badge | No hydration error, no overlay badge, console clean (only the expected 404 resource line on an unknown URL) |
| TC-02 | P0 | Simulated extension | Init script that adds `data-test-ext="1"` to `<body>` and `<html>` before hydration | 1. Open `/`, `/gio-hang`, `/dang-nhap`, `/admin/dang-nhap` at 1366, then `/` and `/gio-hang` at 390 | No hydration error, no overlay; page works normally |
| TC-03 | P0 | Scope kept | Code review of `src/app/layout.tsx` | 1. Inspect where `suppressHydrationWarning` is used | Only on `<html>` and `<body>`; children are not suppressed |
| TC-04 | P1 | Real mismatch still reported | Temporarily (in a scratch copy, not product code) render a child whose server/client text differs | 1. Load the page | A mismatch in a child element is still reported (suppression is not global) |
| TC-05 | P1 | Regression | Signed in demo user | 1. Walk home → product → cart → checkout → order → account | No new console errors; layout and fonts unchanged |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Demo user (`minhanh@example.vn` / `matkhau123`); staff credentials from `frontend/documents/ui-test-guide.md`.

## Out of scope
A real extension in the Owner's own browser profile (Owner confirms in their normal profile that the badge is gone).
