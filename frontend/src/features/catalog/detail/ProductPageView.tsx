"use client";

import { useHydrated } from "@/components/useHydrated";
import { getProductBySlugSync } from "@/lib/api/catalog";
import { CatalogNotFound } from "../CatalogNotFound";
import { ProductArt } from "../ProductArt";
import { useCatalogData } from "../useCatalog";
import { ProductDetail } from "./ProductDetail";
import { ProductBreadcrumb, RelatedProducts } from "./ProductPageParts";

/** Specs shown as the short highlight list; brand and warranty have their own rows in the table. */
const HIGHLIGHT_COUNT = 3;

function PageSkeleton() {
  return (
    <div role="status" aria-label="Đang tải sản phẩm" className="mx-auto max-w-7xl px-3 pt-4 md:px-8">
      <div className="h-5 w-64 animate-pulse rounded bg-line" />
      <div className="mt-4 grid gap-6 lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)] lg:gap-10">
        <div className="aspect-square animate-pulse rounded-slot bg-line" />
        <div className="space-y-3">
          <div className="h-9 w-3/4 animate-pulse rounded bg-line" />
          <div className="h-40 animate-pulse rounded-tile bg-line" />
        </div>
      </div>
    </div>
  );
}

/**
 * The product page. The server knows only the seed catalog, so it cannot tell a product staff just created (or renamed,
 * or hid) from a wrong address: the page is drawn here from the catalog the browser holds (0019). The server HTML is the
 * seed's product (for a slug that exists there); a slug it does not know shows a skeleton until hydration, then either
 * the product or the not-found view (status 200, the accepted mock-phase trade-off of 0018).
 */
export function ProductPageView({ slug }: { slug: string }) {
  const hydrated = useHydrated();
  const product = useCatalogData(() => getProductBySlugSync(slug));
  if (!product) return hydrated ? <CatalogNotFound kind="product" /> : <PageSkeleton />;

  const highlights = product.specs.filter((s) => s.label !== "Thương hiệu").slice(0, HIGHLIGHT_COUNT);
  const slides = product.images.map((_, i) => <ProductArt key={i} product={product} index={i} priority={i === 0} sizes="(min-width: 1024px) 40vw, 100vw" />);

  return (
    <div className="mx-auto max-w-7xl px-3 pt-4 md:px-8">
      <ProductBreadcrumb slug={slug} name={product.name} />
      <div className="mt-4">
        <ProductDetail product={product} slides={slides} highlights={highlights}>
          <div className="mt-10 grid items-start gap-6 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
            <section aria-labelledby="description-heading" className="rounded-slot bg-shell p-5 ring-1 ring-line md:p-6">
              <h2 id="description-heading" className="font-display text-xl font-bold tracking-tight">
                Mô tả sản phẩm
              </h2>
              <p className="mt-3 max-w-[68ch] whitespace-pre-line leading-7 text-ink">{product.description}</p>
            </section>
            <section aria-labelledby="specs-heading" className="rounded-slot bg-shell p-5 ring-1 ring-line md:p-6">
              <h2 id="specs-heading" className="font-display text-xl font-bold tracking-tight">
                Thông số kỹ thuật
              </h2>
              <table className="mt-3 w-full text-sm">
                <caption className="sr-only">Thông số kỹ thuật của {product.name}</caption>
                <tbody>
                  {product.specs.map((row, i) => (
                    <tr key={`${row.label}-${i}`} className={i % 2 === 0 ? "bg-mist" : ""}>
                      <th scope="row" className="w-2/5 px-3 py-2.5 text-left align-top font-medium text-ink-soft">
                        {row.label}
                      </th>
                      <td className="px-3 py-2.5">{row.value}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </section>
          </div>

          <RelatedProducts slug={slug} />
        </ProductDetail>
      </div>
    </div>
  );
}
