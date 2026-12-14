import { foldText } from "../slug";
import type { Category, Page, Product, ProductFacets, ProductQuery, ProductSort } from "../models/catalog";
import { getStockStatus } from "../stock";
import { getAvailableUnits } from "./availability";
import { getCatalogView } from "./catalogStore";

/**
 * Mock adapter: the storefront's read-only catalog. It reads the persisted catalog store (the seed plus staff changes,
 * ticket 0018), and only what the storefront lists: hidden categories, subcategories and products are absent from every
 * result here (menu, listing, search, facets, detail, related, cart lookups). Screens call these functions only; swapping
 * to the real API changes this file, not the screens.
 *
 * Every function has a synchronous twin (`...Sync`) so a client component can recompute after hydration, when the
 * browser's stored catalog is known; the server always answers from the seed.
 */

const DEFAULT_LIMIT = 12;

export function listCategoriesSync(): Category[] {
  return getCatalogView().visibleCategories;
}

export function getCategoryBySlugSync(slug: string): Category | undefined {
  return listCategoriesSync().find((c) => c.slug === slug);
}

export function getProductBySlugSync(slug: string): Product | undefined {
  return getCatalogView().visibleProducts.find((p) => p.slug === slug);
}

export async function listCategories(): Promise<Category[]> {
  return listCategoriesSync();
}

export async function getCategoryBySlug(slug: string): Promise<Category | undefined> {
  return getCategoryBySlugSync(slug);
}

export async function getProductBySlug(slug: string): Promise<Product | undefined> {
  return getProductBySlugSync(slug);
}

/** Products for a set of ids (cart lines); unknown and hidden ids are simply absent from the result, so their lines read as unavailable. */
export async function getProductsByIds(ids: string[]): Promise<Product[]> {
  const wanted = new Set(ids);
  return getCatalogView().visibleProducts.filter((p) => wanted.has(p.id));
}

const effectivePrice = (p: Product) => p.salePrice ?? p.price;

/** Folded text a search term is matched against: name, brand, category and subcategory names. */
function searchText(p: Product): string {
  const category = getCatalogView().categories.find((c) => c.slug === p.categorySlug);
  const sub = category?.children.find((c) => c.slug === p.subcategorySlug);
  return foldText([p.name, p.brand, category?.name, sub?.name].filter(Boolean).join(" "));
}

const SORTERS: Record<ProductSort, (a: Product, b: Product) => number> = {
  popular: (a, b) => b.soldCount - a.soldCount || a.id.localeCompare(b.id),
  newest: (a, b) => b.createdAt.localeCompare(a.createdAt) || a.id.localeCompare(b.id),
  "price-asc": (a, b) => effectivePrice(a) - effectivePrice(b) || a.id.localeCompare(b.id),
  "price-desc": (a, b) => effectivePrice(b) - effectivePrice(a) || a.id.localeCompare(b.id),
};

/** Pure filter + sort over the storefront's catalog (exported for tests; screens use listProducts). */
export function queryProducts(query: ProductQuery = {}, omit: { category?: boolean } = {}): Product[] {
  const { q, categorySlug, subcategorySlug, priceMin, priceMax, availability, flashSaleOnly, featuredOnly, sort } = query;
  const terms = q ? foldText(q).split(" ").filter(Boolean) : [];
  const matches = getCatalogView().visibleProducts.filter((p) => {
    if (!omit.category && categorySlug && p.categorySlug !== categorySlug) return false;
    if (!omit.category && subcategorySlug && p.subcategorySlug !== subcategorySlug) return false;
    if (flashSaleOnly && !p.flashSale) return false;
    if (featuredOnly && !p.featured) return false;
    const price = effectivePrice(p);
    if (priceMin !== undefined && price < priceMin) return false;
    if (priceMax !== undefined && price > priceMax) return false;
    if (availability === "in-stock" && getStockStatus(getAvailableUnits(p)) === "OUT_OF_STOCK") return false;
    if (availability === "out-of-stock" && getStockStatus(getAvailableUnits(p)) !== "OUT_OF_STOCK") return false;
    if (terms.length > 0) {
      const text = searchText(p);
      if (!terms.every((t) => text.includes(t))) return false;
    }
    return true;
  });
  return sort ? matches.sort(SORTERS[sort]) : matches;
}

export function listProductsSync(query: ProductQuery = {}): Page<Product> {
  const { offset = 0, limit = DEFAULT_LIMIT } = query;
  const matches = queryProducts(query);
  return { items: matches.slice(offset, offset + limit), total: matches.length };
}

export async function listProducts(query: ProductQuery = {}): Promise<Page<Product>> {
  return listProductsSync(query);
}

/** Per-category and per-subcategory match counts for the filter panel. */
export function getProductFacetsSync(query: ProductQuery = {}): ProductFacets {
  const categories: Record<string, number> = {};
  const subcategories: Record<string, number> = {};
  for (const p of queryProducts(query, { category: true })) {
    categories[p.categorySlug] = (categories[p.categorySlug] ?? 0) + 1;
    if (query.categorySlug && p.categorySlug === query.categorySlug) {
      subcategories[p.subcategorySlug] = (subcategories[p.subcategorySlug] ?? 0) + 1;
    }
  }
  return { categories, subcategories };
}

export async function getProductFacets(query: ProductQuery = {}): Promise<ProductFacets> {
  return getProductFacetsSync(query);
}

/** Featured products, mixing departments (round-robin across categories). */
export function listFeaturedProductsSync(limit = DEFAULT_LIMIT): Product[] {
  const view = getCatalogView();
  const byCategory = view.visibleCategories.map((c) => view.visibleProducts.filter((p) => p.categorySlug === c.slug && p.featured));
  const mixed: Product[] = [];
  const depth = Math.max(0, ...byCategory.map((list) => list.length));
  for (let i = 0; i < depth; i += 1) {
    for (const list of byCategory) if (list[i]) mixed.push(list[i]);
  }
  return mixed.slice(0, limit);
}

export async function listFeaturedProducts(limit = DEFAULT_LIMIT): Promise<Product[]> {
  return listFeaturedProductsSync(limit);
}

/** Best sellers, highest sold count first. */
export function listBestSellersSync(limit = 10): Product[] {
  return [...getCatalogView().visibleProducts].sort((a, b) => b.soldCount - a.soldCount).slice(0, limit);
}

export async function listBestSellers(limit = 10): Promise<Product[]> {
  return listBestSellersSync(limit);
}

/**
 * Products related to `slug`: same category first (best sellers first), then the same brand,
 * then best sellers from elsewhere so the strip is full. Never includes the product itself.
 */
export function listRelatedProductsSync(slug: string, limit = 8): Product[] {
  const listed = getCatalogView().visibleProducts;
  const current = listed.find((p) => p.slug === slug);
  if (!current) return [];
  const others = listed.filter((p) => p.id !== current.id);
  const bySold = (a: Product, b: Product) => b.soldCount - a.soldCount || a.id.localeCompare(b.id);
  const tiers = [
    others.filter((p) => p.categorySlug === current.categorySlug && p.subcategorySlug === current.subcategorySlug),
    others.filter((p) => p.categorySlug === current.categorySlug),
    others.filter((p) => p.brand === current.brand),
    others,
  ];
  const picked = new Map<string, Product>();
  for (const tier of tiers) {
    for (const p of [...tier].sort(bySold)) {
      if (picked.size >= limit) break;
      if (!picked.has(p.id)) picked.set(p.id, p);
    }
  }
  return [...picked.values()];
}

export async function listRelatedProducts(slug: string, limit = 8): Promise<Product[]> {
  return listRelatedProductsSync(slug, limit);
}
