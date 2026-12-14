import { getCategoryBySlugSync, getProductFacetsSync, listCategoriesSync, listProductsSync } from "@/lib/api/catalog";
import type { Category, Product, ProductFacets } from "@/lib/models/catalog";
import { toProductQuery, type ListingState } from "../listing-url";

/** Everything a listing page draws, read from the storefront catalog in one synchronous pass. */
export interface ListingData {
  categories: Category[];
  /** The category being browsed: the path's, else the `danh_muc` facet, else the one owning `nhom`. */
  category?: Category;
  /** The path's category on a category page; `undefined` there means the page does not exist (any more). */
  pageCategory?: Category;
  items: Product[];
  total: number;
  facets: ProductFacets;
}

/** `pageCategorySlug` is set on category pages (the category comes from the path). Pure over the adapter's current catalog. */
export function computeListing(state: ListingState, pageCategorySlug?: string): ListingData {
  const categories = listCategoriesSync();
  const pageCategory = pageCategorySlug === undefined ? undefined : getCategoryBySlugSync(pageCategorySlug);
  // On search, a subcategory implies its category even if `danh_muc` is missing from the URL.
  const category =
    pageCategory ??
    categories.find((c) => c.slug === state.category) ??
    categories.find((c) => c.children.some((child) => child.slug === state.sub));
  const query = toProductQuery(state, category?.slug);
  const { items, total } = listProductsSync(query);
  return { categories, category, pageCategory, items, total, facets: getProductFacetsSync(query) };
}
