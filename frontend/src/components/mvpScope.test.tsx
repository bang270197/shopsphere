import { render } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { BestSellers } from "@/components/home/BestSellers";
import { CategoryShortcuts } from "@/components/home/CategoryShortcuts";
import { FeaturedProducts } from "@/components/home/FeaturedProducts";
import { HeroCarousel } from "@/components/home/HeroCarousel";
import { OffersArea } from "@/components/home/OffersArea";
import { PromoTiles } from "@/components/home/PromoTiles";
import { SiteFooter } from "@/components/SiteFooter";
import { TrustStrip } from "@/components/TrustStrip";
import { ProductDetail } from "@/features/catalog/detail/ProductDetail";
import { ProductListing } from "@/features/catalog/listing/ProductListing";
import { parseListingParams } from "@/features/catalog/listing-url";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import { SUPPORT_PAGES } from "@/lib/support-pages";

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams(),
  usePathname: () => "/",
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), refresh: vi.fn() }),
}));

// OffersArea embeds the async FlashSale server component; its cards are covered by the product-card assertions below.
vi.mock("@/components/home/FlashSale", () => ({ FlashSale: () => null }));

/**
 * Owner scope (2026-12-12): reviews/ratings, returns/exchanges and complaints are not in the MVP.
 * No storefront surface may display or imply them.
 */
const FORBIDDEN = /đánh giá|nhận xét|đổi trả|đổi hàng|đổi size|trả hàng|hoàn trả|khiếu nại|khiếu kiện|review/i;

function expectClean(container: HTMLElement) {
  expect(container.textContent ?? "").not.toMatch(FORBIDDEN);
  expect(container.querySelector("svg.fill-marigold")).toBeNull(); // the old star glyph
  for (const a of container.querySelectorAll("a")) {
    expect(a.getAttribute("href") ?? "").not.toMatch(/doi-tra|khieu-nai|danh-gia/);
  }
}

describe("MVP scope: no reviews, returns or complaints on the storefront", () => {
  it("home", async () => {
    const { container } = render(
      <>
        <HeroCarousel />
        <PromoTiles />
        <CategoryShortcuts />
        <OffersArea />
        <FeaturedProducts />
        <BestSellers />
        <TrustStrip />
      </>,
    );
    expect(container.querySelectorAll("article").length).toBeGreaterThan(0);
    expectClean(container);
  });

  it("a listing", () => {
    const { container } = render(<ProductListing basePath="/danh-muc/laptop" state={parseListingParams({})} pageCategorySlug="laptop" />);
    expect(container.querySelectorAll("article").length).toBeGreaterThan(0);
    expectClean(container);
  });

  it("every product detail page", () => {
    for (const product of PRODUCTS) {
      const slides = product.images.map((img, i) => <div key={i}>{img.alt}</div>);
      const { container, unmount } = render(<ProductDetail product={product} slides={slides} highlights={[]} />);
      expect(container.textContent, product.slug).toContain("Đã bán");
      expectClean(container);
      unmount();
    }
  });

  it("footer and support page titles", () => {
    const { container } = render(<SiteFooter />);
    expectClean(container);
    for (const title of Object.values(SUPPORT_PAGES)) expect(title).not.toMatch(FORBIDDEN);
  });
});
