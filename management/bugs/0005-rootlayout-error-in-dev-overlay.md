# Bug 0005: Error reported at `RootLayout` (src/app/layout.tsx 32:7) in the Next.js dev overlay

**Status:** Done (Owner duyệt 2026-12-22)
**Priority:** Medium
**Surfaces:** app
**Doc tier:** Light
**Opened:** 2026-12-20
**Reported by:** Owner

## Context
The Owner sees an issue badge at the bottom-left of the screen (Next.js dev indicator) and, when opened, an error pointing at `RootLayout`, `src\app\layout.tsx (32:7)`. Line 32 col 7 is the `<body>` element. The exact message and the page where it appears are **not yet known**. A frequent cause for an error pointing at `<body>`/`<html>` is a hydration mismatch (for example a browser extension adding attributes to `<body>`, or server/client markup differing), but this is a guess, not a finding — reproduce first.
**Auto-persisted:** Yes — 1 surface / correction / no call / internal.

## Plan
- app: reproduce on the dev server (`npm run dev`), open the overlay and capture the full message and the pages where it shows up (try home, listing, product, cart, checkout, order, account and admin pages, desktop and mobile). Try with and without browser extensions (a clean Playwright profile vs. a normal profile) to separate an app defect from an extension-injected mismatch. Fix the root cause in the app; use `suppressHydrationWarning` only if the mismatch is proven to come from outside the app (extensions) and say so in the assessment. Check the browser console and dev overlay are clean on the main pages afterwards.
- Add a regression test if feasible. Write `docs/bug-0005-rootlayout-error-in-dev-overlay/impact-assessment-app.md` and an INDEX row.
- Out of scope: unrelated warnings, redesign.
- Coordination: bug 0004 (horizontal scroll, header) is being fixed by another `app` run at the same time; avoid editing the same lines, and rebase on its changes if both touch `layout.tsx`/header.

## Outcome
**2026-12-20, app.** Reproduced. Overlay message: "A tree hydrated but some attributes of the server rendered HTML didn't match the client properties" with the diff starting at `<html>`/`<body>`. A clean Playwright profile showed no error on 24 customer and admin routes (console and overlay clean), so the app has no defect. Adding an attribute to `<body>` before hydration (extension simulation) reproduced the exact error, so the cause is a browser extension. Fix: `suppressHydrationWarning` on `<html>` and `<body>` in `src/app/layout.tsx:33-34` (children still checked). After the fix the simulation is clean at 1366 and 390. `npm run lint` exit 0, `npm test` 93 files / 1384 tests passed, `npm run build` green. No regression test (root `<html>` not practical in jsdom). Docs: `docs/bug-0005-rootlayout-error-in-dev-overlay/impact-assessment-app.md`. Owner should confirm the badge is gone in their normal profile; if not, send the full overlay text.
- Docs and QA (2026-12-20): [docs/bug-0005-rootlayout-error-in-dev-overlay](../docs/bug-0005-rootlayout-error-in-dev-overlay/) — test-cases (PM/BA), impact assessment (app), qa-report **PASS**.
