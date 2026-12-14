"use client";

import { ProductCard } from "@/features/catalog/ProductCard";
import { useCatalogData } from "@/features/catalog/useCatalog";
import { listBestSellersSync } from "@/lib/api/catalog";
import { EmptyState } from "../EmptyState";
import { SectionHeading } from "../SectionHeading";

export function BestSellers() {
  const products = useCatalogData(() => listBestSellersSync(10));
  return (
    <section aria-labelledby="bestsellers-heading" className="mx-auto max-w-7xl px-3 py-6 md:px-8">
      <SectionHeading
        id="bestsellers-heading"
        title="Sản phẩm bán chạy"
        description="Xếp theo số lượng đã bán"
        href="/khuyen-mai"
      />
      {products.length === 0 ? (
        <EmptyState title="Chưa có dữ liệu bán chạy" message="Bảng xếp hạng sẽ xuất hiện khi có đơn hàng đầu tiên." />
      ) : (
        <ol className="grid grid-cols-2 gap-3 md:grid-cols-4 lg:grid-cols-5">
          {products.map((product, i) => (
            <li key={product.id} className="relative">
              <span
                aria-label={`Hạng ${i + 1}`}
                className={`pointer-events-none absolute left-0 top-3 z-10 rounded-r-sm px-2 py-0.5 font-display text-sm font-bold ${
                  i < 3 ? "bg-marigold text-ink" : "bg-ink text-shell"
                }`}
              >
                {i + 1}
              </span>
              <ProductCard product={product} />
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}
