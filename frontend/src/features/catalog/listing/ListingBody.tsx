"use client";

import Link from "next/link";
import { Suspense } from "react";
import { Breadcrumb } from "@/components/Breadcrumb";
import { RememberListing } from "@/features/cart/RememberListing";
import { TONE_CLASSES } from "@/lib/tones";
import { CatalogNotFound } from "../CatalogNotFound";
import { CategoryIcon } from "../CategoryIcon";
import { ProductCard } from "../ProductCard";
import { buildListingHref, type ListingState } from "../listing-url";
import { useCatalogData } from "../useCatalog";
import { ActiveFilters, activeChips } from "./ActiveFilters";
import { FilterDrawer } from "./FilterDrawer";
import { FilterPanel } from "./FilterPanel";
import type { ListingContext } from "./ListingContext";
import { ListingEmpty } from "./ListingEmpty";
import { computeListing } from "./listingData";
import { LoadMore } from "./LoadMore";
import { SortBar } from "./SortBar";

interface ListingBodyProps {
  basePath: string;
  state: ListingState;
  /** Set on category pages: the category comes from the path. */
  pageCategorySlug?: string;
}

/**
 * The listing's whole body. It reads the catalog through `useCatalogData`, so the server HTML shows the seed catalog and
 * the page follows what staff saved (hidden, renamed or added categories and products, 0018) right after hydration.
 * A category page whose category is hidden, renamed or deleted turns into the not-found view.
 */
export function ListingBody({ basePath, state, pageCategorySlug }: ListingBodyProps) {
  const data = useCatalogData(() => computeListing(state, pageCategorySlug));
  const { categories, category, pageCategory, items, total, facets } = data;
  const categoryInPath = pageCategorySlug !== undefined;
  if (categoryInPath && !pageCategory) return <CatalogNotFound kind="category" />;

  const ctx: ListingContext = { basePath, state, categoryInPath };
  const chips = activeChips(state, category, categoryInPath);
  const clearHref = buildListingHref(
    basePath,
    { ...state, category: undefined, sub: undefined, priceMin: undefined, priceMax: undefined, availability: undefined },
    {},
    categoryInPath,
  );
  const tone = category ? TONE_CLASSES[category.tone] : undefined;
  const title = pageCategory ? pageCategory.name : state.q ? `Kết quả cho “${state.q}”` : "Tất cả sản phẩm";

  const panel = (idPrefix: string) => (
    <FilterPanel ctx={ctx} categories={categories} category={category} facets={facets} idPrefix={idPrefix} />
  );

  return (
    <div className="mx-auto max-w-7xl px-3 pb-12 pt-4 md:px-8">
      <Suspense fallback={null}>
        <RememberListing />
      </Suspense>
      <Breadcrumb
        items={
          pageCategory
            ? [{ label: "Trang chủ", href: "/" }, { label: pageCategory.name }]
            : [{ label: "Trang chủ", href: "/" }, { label: state.q ? "Tìm kiếm" : "Sản phẩm" }]
        }
      />

      {pageCategory && tone ? (
        <header className={`relative mt-3 overflow-hidden rounded-slot px-5 py-5 md:px-8 md:py-7 ${tone.bg} ${tone.fg}`}>
          <CategoryIcon icon={pageCategory.icon} className="pointer-events-none absolute -right-3 -top-3 size-32 opacity-20 md:right-8 md:top-1/2 md:size-44 md:-translate-y-1/2" />
          <h1 className="relative font-display text-2xl font-bold tracking-tight text-ink md:text-4xl">{pageCategory.name}</h1>
          <p className="relative mt-1 text-sm text-ink-soft">{total} sản phẩm</p>
          <ul className="relative mt-4 flex flex-wrap gap-2">
            {pageCategory.children.map((child) => (
              <li key={child.slug}>
                <Link
                  href={buildListingHref(basePath, state, { sub: state.sub === child.slug ? undefined : child.slug }, true)}
                  scroll={false}
                  aria-current={state.sub === child.slug ? "true" : undefined}
                  className={`flex min-h-9 items-center rounded-full px-3.5 text-sm font-medium ${state.sub === child.slug ? "bg-ink text-shell" : "bg-shell text-ink hover:bg-ink hover:text-shell"}`}
                >
                  {child.name}
                </Link>
              </li>
            ))}
          </ul>
        </header>
      ) : (
        <header className="mt-3">
          <h1 className="font-display text-2xl font-bold tracking-tight md:text-3xl">{title}</h1>
          <p className="mt-0.5 text-sm text-ink-soft">{total} sản phẩm</p>
        </header>
      )}

      <div className="mt-5 grid gap-6 lg:grid-cols-[18rem_1fr]">
        <aside aria-label="Bộ lọc" className="hidden lg:block">
          <div className="rounded-slot border border-line bg-shell px-4">{panel("side")}</div>
        </aside>

        <div className="min-w-0">
          <div className="flex items-center gap-3">
            <FilterDrawer activeCount={chips.length} total={total}>
              {panel("sheet")}
            </FilterDrawer>
            <SortBar ctx={ctx} />
          </div>
          {chips.length > 0 && (
            <div className="mt-3">
              <ActiveFilters ctx={ctx} chips={chips} />
            </div>
          )}

          <div className="mt-4">
            {items.length === 0 ? (
              <ListingEmpty clearHref={chips.length > 0 ? clearHref : undefined} query={state.q} categories={categories} />
            ) : (
              <>
                <ul className="grid grid-cols-2 gap-2.5 sm:grid-cols-3 sm:gap-3 xl:grid-cols-4">
                  {items.map((product) => (
                    <li key={product.id}>
                      <ProductCard product={product} />
                    </li>
                  ))}
                </ul>
                <LoadMore ctx={ctx} shown={items.length} total={total} />
              </>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
