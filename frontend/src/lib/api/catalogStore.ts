import type { StockMovement } from "../models/admin";
import type { ArtIcon, Category, Product, Tone } from "../models/catalog";
import { CATEGORIES, PRODUCTS } from "../mock/catalog-data";
import { getStorage } from "./storageSeam";

/**
 * The mock catalog's persisted store (ticket 0018), owned by the adapter and shared with product management (0019).
 *
 * The seed (`mock/catalog-data.ts`: 8 categories, 40 products) is never edited. Staff changes are kept as one JSON
 * document in `localStorage` that overlays it: the full category tree (so order, names, slugs and hidden flags are
 * editable), per-product `patches` and `added` products (both for 0019). No stored document means "the seed".
 *
 * Categories and subcategories have a stable `id` (a seed one is its seed slug). Product records refer to their
 * category by that id in `categorySlug` / `subcategorySlug` at rest; `getCatalogView()` rewrites them to the current
 * slugs, so renaming a slug never orphans a product and the storefront only ever sees slugs.
 *
 * The server has no `localStorage`, so there the view is always the seed: server-rendered storefront pages draw the
 * seed and the browser takes over after hydration (see `features/catalog/useCatalog`).
 */

export const CATALOG_STORAGE_KEY = "shopsphere.mock-catalog";

export interface StoredSubcategory {
  id: string;
  slug: string;
  name: string;
  hidden: boolean;
}

export interface StoredCategory extends StoredSubcategory {
  tone: Tone;
  icon: ArtIcon;
  children: StoredSubcategory[];
}

/** A change to a seed product: each key replaces the seed's value; `null` removes it (a sale price taken off, variants dropped). */
export type ProductPatch = { [K in keyof Product]?: Product[K] | null };

export interface CatalogDoc {
  version: 1;
  /** Counter for the ids of categories and subcategories created by staff. */
  seq: number;
  /** Every category in display order. */
  categories: StoredCategory[];
  /** Field changes to seed products by id (0019). */
  patches: Record<string, ProductPatch>;
  /** Products created by staff (0019); edits to them rewrite the record in place. */
  added: Product[];
  /** The stock history staff-side screens read (0019 writes "Khởi tạo" lines, 0020 the adjustments). Absent in documents saved before 0019. */
  movements?: StockMovement[];
}

export interface CatalogView {
  doc: CatalogDoc;
  /** Every category, hidden ones included, in the public shape (slugs, no ids). */
  categories: Category[];
  /** What the storefront lists: hidden categories and subcategories dropped. */
  visibleCategories: Category[];
  /** Every product, hidden ones included, with the current category slugs. */
  products: Product[];
  /** Products the storefront lists: not hidden themselves and in a visible category and subcategory. */
  visibleProducts: Product[];
  productById: Map<string, Product>;
  isVisible(productId: string): boolean;
  /** Products filed under each category or subcategory id, hidden ones included. */
  productCounts: Map<string, number>;
}

export function seedDoc(): CatalogDoc {
  return {
    version: 1,
    seq: 0,
    categories: CATEGORIES.map((c) => ({
      id: c.slug,
      slug: c.slug,
      name: c.name,
      tone: c.tone,
      icon: c.icon,
      hidden: false,
      children: c.children.map((s) => ({ id: s.slug, slug: s.slug, name: s.name, hidden: false })),
    })),
    patches: {},
    added: [],
  };
}

/** The seed product with a patch applied: `null` deletes the key. */
export function applyPatch(base: Product, patch: ProductPatch): Product {
  const merged: Record<string, unknown> = { ...base };
  for (const [key, value] of Object.entries(patch)) {
    if (value === null) delete merged[key];
    else if (value !== undefined) merged[key] = value;
  }
  // An empty variant list means "no variants".
  if (Array.isArray(merged.variants) && merged.variants.length === 0) delete merged.variants;
  return merged as unknown as Product;
}

/** What the storefront sells of a product: variants staff deactivated are gone, and the stock follows the active ones. */
function storefrontCopy(product: Product): Product {
  if (!product.variants?.some((v) => v.active === false)) return product;
  const variants = product.variants.filter((v) => v.active !== false);
  return { ...product, variants, stock: variants.reduce((sum, v) => sum + v.stock, 0) };
}

/** Builds what everything reads from a stored document. Untouched seed products keep their identity. */
export function materialize(doc: CatalogDoc): CatalogView {
  const categories: Category[] = [];
  const visibleCategories: Category[] = [];
  const productCounts = new Map<string, number>();
  const byId = new Map(doc.categories.map((c) => [c.id, c]));

  for (const c of doc.categories) {
    const children = c.children.map((s) => ({ slug: s.slug, name: s.name }));
    categories.push({ slug: c.slug, name: c.name, tone: c.tone, icon: c.icon, children });
    if (!c.hidden) {
      visibleCategories.push({ slug: c.slug, name: c.name, tone: c.tone, icon: c.icon, children: c.children.filter((s) => !s.hidden).map((s) => ({ slug: s.slug, name: s.name })) });
    }
  }

  const products: Product[] = [];
  const visibleIds = new Set<string>();
  for (const base of [...PRODUCTS, ...doc.added]) {
    const patch = doc.patches[base.id];
    const raw = patch ? applyPatch(base, patch) : base;
    const category = byId.get(raw.categorySlug);
    const sub = category?.children.find((s) => s.id === raw.subcategorySlug);
    productCounts.set(raw.categorySlug, (productCounts.get(raw.categorySlug) ?? 0) + 1);
    productCounts.set(raw.subcategorySlug, (productCounts.get(raw.subcategorySlug) ?? 0) + 1);
    const categorySlug = category?.slug ?? raw.categorySlug;
    const subcategorySlug = sub?.slug ?? raw.subcategorySlug;
    const product = raw.categorySlug === categorySlug && raw.subcategorySlug === subcategorySlug ? raw : { ...raw, categorySlug, subcategorySlug };
    products.push(product);
    const sellable = !product.variants || product.variants.length === 0 || product.variants.some((v) => v.active !== false);
    if (!product.hidden && sellable && category && !category.hidden && sub && !sub.hidden) visibleIds.add(product.id);
  }

  return {
    doc,
    categories,
    visibleCategories,
    products,
    visibleProducts: products.filter((p) => visibleIds.has(p.id)).map(storefrontCopy),
    productById: new Map(products.map((p) => [p.id, p])),
    isVisible: (id) => visibleIds.has(id),
    productCounts,
  };
}

let seed: CatalogView | null = null;

/** The view of the untouched seed (what the server renders). */
export function seedCatalogView(): CatalogView {
  return (seed ??= materialize(seedDoc()));
}

function isDoc(value: unknown): value is CatalogDoc {
  if (typeof value !== "object" || value === null) return false;
  const v = value as Record<string, unknown>;
  return v.version === 1 && typeof v.seq === "number" && Array.isArray(v.categories) && Array.isArray(v.added) && typeof v.patches === "object" && v.patches !== null;
}

let seedOnly = 0;

/**
 * Runs `fn` as the server would: against the seed, ignoring the browser's stored catalog. Components use it for their
 * first render so it matches the server HTML; they switch to the stored catalog right after hydration.
 */
export function runSeedOnly<T>(fn: () => T): T {
  seedOnly += 1;
  try {
    return fn();
  } finally {
    seedOnly -= 1;
  }
}

export function isSeedOnly(): boolean {
  return seedOnly > 0;
}

function readRaw(): string | null {
  try {
    return getStorage()?.getItem(CATALOG_STORAGE_KEY) ?? null;
  } catch {
    return null;
  }
}

let cache: { raw: string; view: CatalogView } | null = null;

/** The current catalog: the stored overlay when there is one, else the seed (always the seed on the server). */
export function getCatalogView(): CatalogView {
  if (seedOnly > 0) return seedCatalogView();
  const raw = readRaw();
  if (raw === null) return seedCatalogView();
  if (cache && cache.raw === raw) return cache.view;
  try {
    const parsed: unknown = JSON.parse(raw);
    if (isDoc(parsed)) {
      const view = materialize(parsed);
      cache = { raw, view };
      return view;
    }
  } catch {
    /* a malformed document reads as the seed */
  }
  return seedCatalogView();
}

/** A private copy of the current document, to change and `writeCatalogDoc`. */
export function readCatalogDoc(): CatalogDoc {
  const view = getCatalogView();
  return structuredClone(view.doc);
}

/** The stored document as text (empty when the seed is in use): the `useSyncExternalStore` snapshot. */
export function getCatalogSnapshot(): string {
  return readRaw() ?? "";
}

const listeners = new Set<() => void>();

export function subscribeCatalog(onChange: () => void): () => void {
  listeners.add(onChange);
  if (typeof window !== "undefined") window.addEventListener("storage", onChange);
  return () => {
    listeners.delete(onChange);
    if (typeof window !== "undefined") window.removeEventListener("storage", onChange);
  };
}

export function writeCatalogDoc(doc: CatalogDoc): void {
  const raw = JSON.stringify(doc);
  try {
    getStorage()?.setItem(CATALOG_STORAGE_KEY, raw);
  } catch {
    /* storage full or blocked: the next read falls back to the last stored state */
  }
  cache = { raw, view: materialize(doc) };
  listeners.forEach((l) => l());
}

/** Drops every staff change: the seed catalog again. */
export function resetCatalog(): void {
  try {
    getStorage()?.removeItem(CATALOG_STORAGE_KEY);
  } catch {
    /* ignore */
  }
  cache = null;
  listeners.forEach((l) => l());
}

/** The category (hidden or not) with this current slug, for a product's placeholder artwork and order snapshot. */
export function findCategory(slug: string): Category | undefined {
  return getCatalogView().categories.find((c) => c.slug === slug);
}

/**
 * The category a product is filed under now. A product object may be older than the catalog (server-rendered with the
 * seed's slugs), so the product is looked up by id first and its given slug is only the fallback.
 */
export function findCategoryOf(product: Pick<Product, "id" | "categorySlug">): Category | undefined {
  return findCategory(getCatalogView().productById.get(product.id)?.categorySlug ?? product.categorySlug);
}
