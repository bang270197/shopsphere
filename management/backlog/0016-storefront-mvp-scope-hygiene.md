# Backlog 0016: Storefront — remove surfaces that imply out-of-MVP features

**Status:** Done (Owner duyệt 2026-12-22)  ·  **Priority:** Medium  ·  **Surfaces:** app  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere Storefront UI

## Context
Owner (2026-12-12): reviews, returns/exchanges (đổi trả) and complaints are **not** in the agreed MVP and must not be added. Some already-built screens (0006–0008) show things that imply them. **Auto-persisted:** No — Owner stated the scope; the concrete list below is the PM's reading and the Owner may veto any item before this ticket starts.

## Plan (PM defaults)
- app: audit `frontend/src` (grep "đánh giá", "đổi trả", "hoàn trả", "khiếu nại", "review", rating components) and:
  1. **Remove the star-rating and review-count display** from product cards, the detail page and listing/sort/filter code (it implies a review system that does not exist). Keep `soldCount` ("Đã bán"), which is sales data. Drop `rating`/`reviewCount` from the product model and fixtures only if nothing else needs them (flag the model change — it is a draft-contract field).
  2. **Reword the home trust strip, footer and promo copy** so nothing promises returns/exchanges ("đổi trả" → neutral, e.g. "Giao hàng toàn quốc · Thanh toán linh hoạt · Hỗ trợ khách hàng").
  3. **Support/policy pages** (`/ho-tro/[slug]`): remove or retitle any page about đổi trả / hoàn trả; keep purely informational pages that match built behaviour (shipping, payment methods, order cancellation and refund-on-cancel). Do not add a complaints page or a contact-for-complaint form.
  4. Make sure no order screen contains review/return/complaint buttons (0011–0015 tests already assert this; extend if gaps appear).
- Out of scope: adding anything new.

## Verification
`npm run lint`, `npm test` (counts; update fixtures/tests that assumed ratings), `npm run build`; grep over `frontend/src` shows no remaining user-visible "đánh giá sản phẩm", "đổi trả", "khiếu nại" strings; screenshots of home, a listing, a product page and the footer (desktop + ~390–500px); PM re-runs lint/test.

## Outcome
- Changed (`frontend/src`): deleted `features/catalog/Rating.tsx`; removed rating/review count from `ProductCard`, `ProductDetail`, `lib/models/catalog.ts` (`Product.rating`/`reviewCount` dropped — draft-contract change) and all 40 fixture rows; spec row "Bảo hành / đổi trả" → "Bảo hành" (only when a manufacturer warranty exists); removed returns/exchange wording from `catalog-detail.ts` warranties; `TrustStrip` now Giao hàng toàn quốc · Thanh toán linh hoạt · Hỗ trợ khách hàng (3 columns); support page `doi-tra-hoan-tien` → `huy-don-hang` "Hủy đơn hàng và hoàn tiền" (still the under-construction placeholder; matches built refund-on-cancel); new guard test `components/mvpScope.test.tsx` (home, listing, all 40 product pages, footer, support titles).
- Verified via (agent): tsc/lint clean; 765 tests / 53 files; build twice green; `next start` smoke 200 on home, listing, product; grep for the forbidden strings leaves only the guard regexes in `mvpScope.test.tsx` and `orderTestKit.ts`; screenshots 1366 of home/listing/product/footer; the 390 product render looked cropped (agent believes headless minimum-width artifact, unverified); the new trust strip was not seen in a screenshot (checked in HTML and test).
- Verified via (PM, independent): `npm run lint` exit 0; `npm test` 53 files / 765 passed; `npm run build` exit 0; no dev server left. PM did not view screenshots.
- Open for the Owner: `OffersArea.tsx:24` still says "Hoàn 5% khi trả bằng ví điện tử" (cashback promo, not a return; invented offer — drop it?). Backend DTOs should not carry `rating`/`reviewCount` when the catalog module is built.
- To verify by the Owner: the 390px product page (possible crop) and the three-item trust strip.
- Harness delta: async server components nested in other components (`FlashSale` inside `OffersArea`) cannot render under vitest/jsdom; mock them.
