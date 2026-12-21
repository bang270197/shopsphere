# Impact assessment: error at `RootLayout` in the Next.js dev overlay (app)

**Ticket:** [bugs/0005-rootlayout-error-in-dev-overlay.md](../../bugs/0005-rootlayout-error-in-dev-overlay.md) · **Tier:** Light · **Date:** 2026-12-20
**Severity:** Low (dev-only noise, no user-visible effect) · **Fix risk:** Low

## 1. The defect
- **Symptom:** the Next.js dev indicator (bottom-left) shows an issue; opened, it points at `RootLayout`, `src/app/layout.tsx` 32:7 (the `<body>` tag).
- **Message (captured from the overlay, reproduced):** `Console Error: A tree hydrated but some attributes of the server rendered HTML didn't match the client properties. This won't be patched up.` The client/server diff starts at `<html lang="vi" className="bricolage_...">` / `<body ...>`. React's own text adds: "It can also happen if the client has a browser extension installed which messes with the HTML before React loaded."
- **Root cause:** not an app defect. A browser extension (Grammarly, dark-mode, password manager, translator and similar) writes attributes onto `<html>`/`<body>` before React hydrates, so the DOM no longer matches the server HTML. The root layout is the first element that carries attributes, so the overlay blames it. Fixed at `src/app/layout.tsx:33-34` by `suppressHydrationWarning` on `<html>` and `<body>` (one level deep only: children are still checked).
- **Trigger conditions:** only in a browser profile with an attribute-injecting extension, dev mode (the overlay is dev-only). Not reproducible in a clean profile.
- **Evidence it is not the app:** a clean Playwright Chromium profile (no extensions) on 24 routes, console and overlay clean (see section 4). Same profile with an init script that adds `data-new-gr-c-s-check-loaded` to `<body>` before hydration reproduced the exact message above on `/` and `/gio-hang`.
- **Why tests didn't catch it:** jsdom unit tests do not hydrate the root `<html>`/`<body>` and have no extensions. **Test added:** none. Rendering `RootLayout` (with `<html>` and `next/font`) in Vitest is not practical, and a source-text assertion would be brittle. The regression check is the Playwright injection run below, repeatable from the scratch script.

```mermaid
sequenceDiagram
  participant S as Server (SSR)
  participant X as Extension
  participant R as React hydrate
  S->>X: HTML with body class only
  X->>X: adds data-* attribute to body
  X->>R: DOM differs from server HTML
  Note over R: BEFORE: hydration mismatch, error at RootLayout body (dev overlay)
  Note over R: AFTER: suppressHydrationWarning on html/body, no warning, children still verified
```

## 2. Impact of the bug (before the fix)
- **Who/what was affected:** developers (and the Owner) running `npm run dev` with such an extension. Nothing in production builds; no user-visible behavior change.
- **Data impact:** none.
- **Duration & scale:** since the root layout existed; per page load with the extension active.
- **Workaround that existed:** disable the extension or use a clean profile / incognito.

## 3. Impact of the fix (what it changes)
- **Files changed:** `frontend/src/app/layout.tsx:31-34` (two props and a comment).
- **Behavior visible to consumers:** none. Hydration warnings for attribute differences on `<html>` and `<body>` themselves are silenced; real mismatches in any child (Server/Client components under `<body>`) are still reported.
- **Contract touched?** no · **Other surfaces affected:** none · **Data/migration impact:** none.
- **Coordination:** bug 0004 (header, 320px) was edited by another run at the same time; this change touches only the `<html>`/`<body>` opening tags and does not overlap the header.

## 4. Regression risk
```mermaid
flowchart LR
  F[layout.tsx html/body props] --> H[Hydration warnings on html/body attrs only]
  F --> C[Children: still checked]
```
- **Areas that could break:** a genuine server/client attribute difference on `<html>`/`<body>` would now be silent. None exist today (`lang`, font variable classes and body classes are static).
- **Verification:** `npm run lint` exit 0; `npm test` 93 files / 1384 tests passed; `npm run build` green (Next 16.5.1, all routes listed). Playwright clean profile, desktop 1366: customer (`/`, `/danh-muc/laptop`, `/tim-kiem`, `/gio-hang`, `/dang-nhap`, `/dang-ky`, `/ve-chung-toi`, product, `/tai-khoan*`, `/don-hang`, order detail and tracking, `/khuyen-mai`, `/hang-moi`, `/flash-sale`, `/dev/trang-thai-don-hang`) and admin (`/admin`, products, new product, categories, inventory, orders, fulfilment, staff): console clean, no overlay. Only `/abc` logs the expected 404 resource line. With the extension simulation after the fix: `/`, `/gio-hang`, `/dang-nhap`, `/admin/dang-nhap` at 1366 and `/`, `/gio-hang` at 390: console clean, no overlay.
- **Not covered:** a real extension install (simulated by an init script); no automated test (see section 1).

## 5. Rollout & rollback
- **Deploy notes:** none; ships with the next build. **Rollback:** remove the two `suppressHydrationWarning` props.
- **Post-fix checks:** open the dev server in the Owner's normal profile; the badge should be gone. If it persists, copy the overlay text: a different message would mean a separate defect.

## 6. Follow-ups
- None. If the Owner still sees an issue in their normal profile with the new layout, it is a different error and needs its full message.
