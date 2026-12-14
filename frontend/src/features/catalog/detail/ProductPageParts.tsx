"use client";

import type { ReactNode } from "react";
import { Breadcrumb } from "@/components/Breadcrumb";
import { SectionHeading } from "@/components/SectionHeading";
import { getCategoryBySlugSync, getProductBySlugSync, listRelatedProductsSync } from "@/lib/api/catalog";
import { CatalogNotFound } from "../CatalogNotFound";
import { ProductCard } from "../ProductCard";
import { useCatalogData } from "../useCatalog";

/**
 * Pieces of the product page that depend on the catalog staff can change (0018). The server renders them from the seed;
 * after hydration they follow the saved catalog: a product whose category (or itself) is hidden becomes "not found",
 * and the breadcrumb and related strip use the current category names and slugs.
 */

/** Shows `children` (the server-rendered page) unless the storefront no longer lists the product. */
export function ProductGate({ slug, children }: { slug: string; children: ReactNode }) {
  const listed = useCatalogData(() => getProductBySlugSync(slug) !== undefined);
  return listed ? <>{children}</> : <CatalogNotFound kind="product" />;
}

export function ProductBreadcrumb({ slug, name }: { slug: string; name: string }) {
  const category = useCatalogData(() => {
    const product = getProductBySlugSync(slug);
    return product ? getCategoryBySlugSync(product.categorySlug) : undefined;
  });
  return (
    <Breadcrumb
      items={[
        { label: "Trang chủ", href: "/" },
        ...(category ? [{ label: category.name, href: `/danh-muc/${category.slug}` }] : []),
        { label: name },
      ]}
    />
  );
}

export function RelatedProducts({ slug }: { slug: string }) {
  const { related, categoryName } = useCatalogData(() => {
    const product = getProductBySlugSync(slug);
    return {
      related: listRelatedProductsSync(slug, 8),
      categoryName: product ? getCategoryBySlugSync(product.categorySlug)?.name : undefined,
    };
  });
  if (related.length === 0) return null;
  return (
    <section aria-labelledby="related-heading" className="mt-10 pb-6">
      <SectionHeading id="related-heading" title="Sản phẩm liên quan" description={categoryName ? `Cùng ngành hàng ${categoryName} và gợi ý khác` : undefined} />
      <ul className="grid grid-cols-2 gap-3 md:grid-cols-4">
        {related.map((p) => (
          <li key={p.id}>
            <ProductCard product={p} />
          </li>
        ))}
      </ul>
    </section>
  );
}
