import { BestSellers } from "@/components/home/BestSellers";
import { CategoryShortcuts } from "@/components/home/CategoryShortcuts";
import { FeaturedProducts } from "@/components/home/FeaturedProducts";
import { HeroCarousel } from "@/components/home/HeroCarousel";
import { OffersArea } from "@/components/home/OffersArea";
import { PromoTiles } from "@/components/home/PromoTiles";
import { TrustStrip } from "@/components/TrustStrip";

export default function HomePage() {
  return (
    <>
      <h1 className="sr-only">ShopSphere: mua sắm trực tuyến, giao hàng toàn quốc</h1>
      <section aria-label="Banner và chương trình khuyến mãi" className="mx-auto grid max-w-7xl gap-3 px-3 pt-4 md:px-8 lg:grid-cols-[2fr_1fr]">
        <HeroCarousel />
        <PromoTiles />
      </section>
      <CategoryShortcuts />
      <OffersArea />
      <FeaturedProducts />
      <BestSellers />
      <TrustStrip />
    </>
  );
}
