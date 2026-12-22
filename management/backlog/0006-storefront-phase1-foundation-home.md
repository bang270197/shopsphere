# Backlog 0006: Storefront phase 1 — foundation + home page

**Status:** Done (Owner duyệt 2026-12-22)  ·  **Priority:** High  ·  **Surfaces:** app  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere Storefront UI (phase 1 of 5; design = ticket 0005 — read it in full first)

## Context
Owner approved the design in 0005 and delegated visual decisions to the PM. Owner is separately working out the feature list with the PM, so **keep the mock data model easy to extend** (fields may be added later) and do not invent features beyond this ticket.
**Auto-persisted:** No — Owner approved the design.

## Plan
- app (`../projects/shopsphere/frontend`), after reading `documents/` (law) and `frontend-design/guide.md`:
  1. Write the short design plan (tokens, layout idea, what makes it specific to a Vietnamese marketplace; mobile-first) and put tokens in the Tailwind `@theme`/CSS variables. Keep the existing brand colors (lagoon, marigold) and add a discount red. Replace the placeholder shell look as needed.
  2. Shared building blocks: header (logo, central search box, cart icon with count badge, account entry), category navigation (desktop mega-menu or dropdown, mobile drawer), footer (Vietnamese: about, customer support, policies, payment methods, contact), product card (image, name, price, sale price + discount % badge, rating, sold count), price component using one shared VND formatter (`Intl.NumberFormat('vi-VN')`, output like `1.250.000₫`), section heading, skeleton/empty states.
  3. Mock catalog: ~40 products in 8 categories (điện thoại & máy tính bảng, laptop, điện tử & âm thanh, gia dụng, thời trang, mẹ & bé, sức khỏe & làm đẹp, sách & văn phòng phẩm) with typed models (`Product`, `Category`) in `src/lib/` and a **mock adapter** behind `src/lib/api/` (read functions only for now). Local placeholder artwork per category (no external or unlicensed images, no network).
  4. Home page `/` — Owner's requirements (2026-12-12), all of these and in this order of importance:
     - **Logo and ShopSphere brand identity** (logo mark + wordmark, consistent in header and footer).
     - **Main navigation bar** (e.g. Trang chủ, Danh mục, Khuyến mãi, Hàng mới, Hỗ trợ).
     - **Product search bar** (central, prominent; submits to `/tim-kiem?q=`, which may be a placeholder page this phase).
     - **Product categories** (category menu + category shortcut tiles for the 8 mock categories).
     - **Advertising banners and promotion programmes** (hero banner carousel/area plus promo tiles).
     - **Featured products** — "Sản phẩm nổi bật" section (product cards).
     - **Best sellers** — "Sản phẩm bán chạy" section (product cards, ranked or with "Đã bán" counts).
     - **Offers/promotions introduction area** — a section introducing current ưu đãi (e.g. vouchers, free shipping, payment offers, flash sale with countdown).
     - **Customer account entry** (Đăng nhập / Đăng ký, or account menu; links to placeholders this phase).
     - **Cart icon with item count** (badge reads from a client cart store; starts at 0, ready for phase 3).
     Add a short benefit/trust strip (giao hàng, đổi trả, thanh toán) and a Vietnamese footer; these are PM additions, keep them light. "Gợi ý hôm nay" is dropped from the earlier plan.
  5. All user-facing text in Vietnamese with correct diacritics; nav links to routes not built yet must not 404 — render a clean "Trang đang được xây dựng" placeholder page for them rather than inert spans.
- Out of scope: search/category/product pages (phase 2), cart (phase 3), auth, admin, any backend call.

## Verification
`npm run lint` clean; `npm test` green with counts (add tests for the VND formatter and the mock adapter); `npm run build` green; dev server smoke (HTTP 200 on `/`); screenshots at desktop and ~500px width with the design plan reported; no external network requests for images/fonts at runtime if avoidable (note build-time Google Fonts dependency).
No git commands; do not commit.

## Outcome
- Files changed: `frontend/src/` — tokens (`globals.css`), layout (lang `vi`, Be Vietnam Pro + Bricolage Grotesque, Vietnamese subset), header/mega-menu/mobile drawer/footer, home page sections (hero carousel, promo tiles, category shortcuts, offers area + flash sale with countdown, featured, best sellers, trust strip), `features/catalog/*` (ProductCard, Price, ProductArt…), `features/cart/cartStore.ts` + `CartBadge`, `lib/models/catalog.ts`, `lib/mock/*` (40 products, 8 categories, 13 products with variants, sku/images/specs), `lib/api/catalog.ts` mock adapter, VND formatter, 12 fixed + 4 dynamic placeholder routes.
- Verified via (agent): lint clean; 30 tests / 7 files green; `next build` 22/22 static pages; dev smoke 200 on `/` and 10 other routes; CDP screenshots at 1366 / 500 / 390px (no horizontal overflow); mega-menu and drawer checked.
- Verified via (PM, independent): `npm run lint` exit 0; `npm test` 7 files / 30 tests passed; `npm run build` exit 0, 22 static pages. PM did not view the screenshots or run the dev server.
- Data model added for later phases: stock, soldCount, createdAt, brand, subcategories, rating, sku, images[3], specs[], variants[] (13 products). Rule: product stock = sum of variant stock; product price = cheapest variant.
- Mock content to replace later: hotline `1900 6868`, email, address, fictional brands, category-art placeholders (`images[].url` swaps in real photos).
- Harness delta: use CDP `Emulation.setDeviceMetricsOverride` for narrow-width screenshots (plain `chrome --screenshot` is unreliable); `docs`: `frontend/documents/architecture/01-overview.md` should mention the mock adapter and `lib/models` as the draft API contract — added by PM.
