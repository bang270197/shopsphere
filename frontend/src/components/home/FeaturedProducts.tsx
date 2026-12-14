"use client";

import { ProductCard } from "@/features/catalog/ProductCard";
import { useCatalogData } from "@/features/catalog/useCatalog";
import { listFeaturedProductsSync } from "@/lib/api/catalog";
import { EmptyState } from "../EmptyState";
import { SectionHeading } from "../SectionHeading";

export function FeaturedProducts() {
  const products = useCatalogData(() => listFeaturedProductsSync(10));
  return (
    <section aria-labelledby="featured-heading" className="mx-auto max-w-7xl px-3 py-6 md:px-8">
      <SectionHeading
        id="featured-heading"
        title="Sản phẩm nổi bật"
        description="Được chọn từ nhiều ngành hàng"
        href="/khuyen-mai"
      />
      {products.length === 0 ? (
        <EmptyState title="Chưa có sản phẩm nổi bật" message="Sản phẩm sẽ xuất hiện ở đây khi cửa hàng cập nhật danh mục." />
      ) : (
        <ul className="grid grid-cols-2 gap-3 md:grid-cols-4 lg:grid-cols-5">
          {products.map((product) => (
            <li key={product.id}>
              <ProductCard product={product} />
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
