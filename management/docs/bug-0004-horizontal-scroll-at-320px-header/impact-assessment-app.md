# Impact assessment — Page scrolls horizontally at 320px wide (site header) (app)

**Ticket:** [bugs/0004-horizontal-scroll-at-320px-header.md](../../bugs/0004-horizontal-scroll-at-320px-header.md) · **Tier:** Light · **Date:** 2026-12-20
**Severity:** Low · **Fix risk:** Low

## 1. The defect
- **Symptom:** at a 320px viewport every storefront page scrolled sideways by ~10px (`scrollWidth` 330 vs `clientWidth` 320).
- **Root cause:** the mobile header row in `frontend/src/components/SiteHeader.tsx` (drawer button + logo + account + cart, all `shrink-0`/fixed) needs ~22px more than the 296px content box at 320px, so the `nav` (right edge 330px) pokes out of the viewport. A second, independent cause on account pages (`/tai-khoan*`): the single-column grid in `frontend/src/features/identity/AccountShell.tsx` had an implicit `auto` column, so the 4-tab nav's min-content pushed the card to 331px.
- **Trigger conditions:** viewport < ~330px. 340px and above never overflowed.
- **Why tests didn't catch it:** jsdom has no layout, and no check existed at 320px → **test added:** `frontend/src/components/SiteHeader.test.tsx` (pins the narrow-width classes only; the real measurement is the browser run below).

```mermaid
sequenceDiagram
  participant U as User @320px
  participant H as SiteHeader row
  U->>H: load any storefront page
  Note over H: BEFORE: row content 318px wide in a 296px box, nav right edge 330px, scrollWidth 330
  H-->>U: horizontal scrollbar (about 10px)
  Note over H: AFTER: below 360px px-2, gap-1, nav gap-0, wordmark text-lg, so the row fits, scrollWidth 320
  H-->>U: no horizontal scroll
```

## 2. Impact of the bug (before the fix)
- **Who/what was affected:** customers on 320px-wide phones (all storefront pages, including login/cart/checkout). Admin has its own shell and was not affected by the header.
- **Data impact:** none.
- **Duration & scale:** since the header was introduced; cosmetic wobble, no blocked flows.
- **Workaround that existed:** none needed; zoom/rotate.

## 3. Impact of the fix (what it changes)
- **Files / modules changed:** `frontend/src/components/SiteHeader.tsx` (row `max-[359px]:px-2 max-[359px]:gap-1`, nav `max-[359px]:gap-0`), `frontend/src/components/Logo.tsx` (wordmark `max-[359px]:text-lg`), `frontend/src/features/identity/AccountShell.tsx` (`grid-cols-1`), new `frontend/src/components/SiteHeader.test.tsx`.
- **Behavior visible to consumers:** only viewports under 360px: header is 8px tighter per side and the wordmark is one text step smaller (text-xl to text-lg; Logo is also used in the footer/other places and shrinks there too under 360px). 360px and above are byte-for-byte unchanged in CSS output for those utilities.
- **Contract touched?** no · **Other surfaces affected:** none · **Data / migration impact:** none.

## 4. Regression risk
```mermaid
flowchart LR
  F[SiteHeader / Logo / AccountShell classes] --> A[All storefront pages at <360px]
  F --> B[Account pages: tab nav width]
  F --> C[Footer logo]
```
- **Areas that could break:** header layout < 360px (touch targets stay 44px high, widths unchanged); account tab nav now truncates inside the card instead of widening it (labels remain visible at 320px: measured no overflow).
- **Tests covering them:** `SiteHeader.test.tsx` (1) · full suite 93 files / 1384 tests green; `npm run lint` clean; `npm run build` green.
- **Browser check (Playwright, Chromium, dev server :3000), `documentElement.scrollWidth` vs `clientWidth`:** BEFORE at 320: 330/320 on every storefront page (331 on `/dang-nhap`, `/dang-ky`, `/tai-khoan*` when signed in); at 360/390/1366: equal. AFTER: equal (no overflow) at 320, 340, 360, 390, 1366 on `/`, a category, a product, `/gio-hang`, `/thanh-toan`, `/tim-kiem` (with and without results), `/dang-nhap`, `/dang-ky`, `/tai-khoan`, `/tai-khoan/cap-nhat`, `/tai-khoan/dia-chi`, `/don-hang`, an order detail, `/theo-doi`, `/ho-tro/...`, `/ve-chung-toi`, `/khuyen-mai`, a 404. Admin at 320/340/360/390: `/admin`, `san-pham`, `san-pham/moi`, `danh-muc`, `don-hang`, `xu-ly-giao-hang`, `nhan-vien` fine.
- **Not covered:** visual screenshot review was not captured; real devices not tested; `/admin/ton-kho` still overflows (see follow-ups).

## 5. Rollout & rollback
- **Deploy notes:** none (CSS classes only). **Rollback:** revert the three class edits and delete `SiteHeader.test.tsx`.
- **Post-fix checks:** open `/` and `/tai-khoan` at 320px, confirm no horizontal scrollbar.

## 6. Follow-ups
- **Page-specific, not fixed (out of scope):** `/admin/ton-kho` overflows horizontally at 320, 340 and 360px (`scrollWidth` 365): a `shrink-0` / `whitespace-nowrap` tab row (`InventoryPage.tsx:44`) is not contained in an `overflow-x-auto`/`min-w-0` wrapper. Needs its own bug ticket. The storefront `shrink-0` chip rows (category/search/order tabs) are already inside scroll containers and do not widen the page.
