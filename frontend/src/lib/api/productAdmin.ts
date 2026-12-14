import type {
  AdminProduct,
  AdminProductPage,
  AdminProductQuery,
  AdminProductRow,
  AdminProductSort,
  AdminVariant,
  ProductFieldErrors,
  ProductInput,
  StockMovement,
  VariantInput,
} from "../models/admin";
import type { Product, ProductVariant } from "../models/catalog";
import { foldText } from "../slug";
import { getStockStatus } from "../stock";
import { PRODUCTS } from "../mock/catalog-data";
import { getCatalogView, readCatalogDoc, writeCatalogDoc, type CatalogDoc, type CatalogView, type ProductPatch } from "./catalogStore";
import { commerceError } from "./commerceErrors";
import { inventorySkus } from "./inventory";
import type { MockDb } from "./mockDb";
import {
  BRAND_SPEC_LABEL,
  PRODUCT_SLUG_TAKEN_MESSAGE,
  SKU_TAKEN_MESSAGE,
  cheapestPrice,
  cleanSpecs,
  cleanText,
  normalizeSku,
  productSlug,
  validateProductInput,
  validateSku,
} from "./productRules";
import { cleanName } from "./categoryRules";
import { vietnamDate } from "./accountRules";
import { requireStaffCan } from "./staff";
import { load } from "./transaction";

/**
 * Mock back-office adapter for products (ticket 0019). Every function re-checks the staff permission through
 * `requireStaffCan` (`products.view` to read, `products.manage` to change) and throws a typed error: `FORBIDDEN`,
 * `VALIDATION_FAILED` (details: `ProductFieldErrors`), `SKU_TAKEN` and `SLUG_TAKEN` (details: `ProductFieldErrors`).
 * Changes go to the persisted catalog store the storefront reads. Orders and their price snapshots live in the mock
 * database and are never touched here, so editing a price or hiding a product affects future orders only.
 */

const DEFAULT_LIMIT = 20;

type Staffer = ReturnType<typeof requireStaffCan>;

function readAccess(): { db: MockDb; nowMs: number } {
  const state = load();
  requireStaffCan(state.db, "products.view");
  return state;
}

function writeAccess(): { db: MockDb; nowMs: number; staff: Staffer } {
  const state = load();
  const staff = requireStaffCan(state.db, "products.manage");
  return { ...state, staff };
}

const validationError = (fields: Record<string, string>, extra?: Omit<ProductFieldErrors, "fields">) =>
  commerceError("VALIDATION_FAILED", "Vui lòng kiểm tra lại các trường được đánh dấu.", { fields, ...extra } satisfies ProductFieldErrors);

const notFound = () => commerceError("VALIDATION_FAILED", "Không tìm thấy sản phẩm này. Có thể nó đã bị thay đổi ở nơi khác.", { fields: {} } satisfies ProductFieldErrors);

// ---------------------------------------------------------------- reading

export function categoryIdsOf(view: CatalogView, product: Product): { categoryId: string; subcategoryId: string } {
  const category = view.doc.categories.find((c) => c.slug === product.categorySlug);
  const sub = category?.children.find((s) => s.slug === product.subcategorySlug);
  return { categoryId: category?.id ?? product.categorySlug, subcategoryId: sub?.id ?? product.subcategorySlug };
}

function ordersWith(db: MockDb, productId: string, variantSku?: string) {
  return db.orders.filter((o) => o.lines.some((l) => l.productId === productId && (variantSku === undefined || l.variantSku === variantSku)));
}

function holdsOn(db: MockDb, productId: string, variantSku?: string): { orders: number; units: number } {
  let orders = 0;
  let units = 0;
  for (const order of db.orders) {
    if (order.reservation !== "HELD") continue;
    const lines = order.lines.filter((l) => l.productId === productId && (variantSku === undefined || l.variantSku === variantSku));
    if (lines.length === 0) continue;
    orders += 1;
    units += lines.reduce((sum, l) => sum + l.quantity, 0);
  }
  return { orders, units };
}

function toRow(view: CatalogView, db: MockDb, skus: ReturnType<typeof inventorySkus>, product: Product): AdminProductRow {
  const ids = categoryIdsOf(view, product);
  const category = view.categories.find((c) => c.slug === product.categorySlug);
  const sub = category?.children.find((s) => s.slug === product.subcategorySlug);
  const active = new Set((product.variants ?? []).filter((v) => v.active !== false).map((v) => v.sku));
  const mine = skus.filter((s) => s.productId === product.id && (s.variantSku === undefined || active.has(s.variantSku)));
  const onHand = mine.reduce((sum, s) => sum + s.onHand, 0);
  const reserved = mine.reduce((sum, s) => sum + s.reserved, 0);
  const available = mine.reduce((sum, s) => sum + s.available, 0);
  const image = product.images[0];
  const listed = view.isVisible(product.id);
  return {
    id: product.id,
    sku: product.sku,
    slug: product.slug,
    name: product.name,
    brand: product.brand,
    thumbnail: { alt: image?.alt ?? product.name, ...(image?.url ? { url: image.url } : {}), tone: category?.tone ?? "slate", icon: category?.icon ?? "book" },
    ...ids,
    categoryName: category?.name ?? "",
    subcategoryName: sub?.name ?? "",
    price: product.price,
    ...(product.salePrice !== undefined && product.salePrice < product.price ? { salePrice: product.salePrice } : {}),
    variantCount: active.size,
    hidden: product.hidden === true,
    listed,
    hiddenByCategory: product.hidden !== true && !listed,
    onHand,
    reserved,
    available,
    stockStatus: getStockStatus(available),
    reservations: holdsOn(db, product.id),
    createdAt: product.createdAt,
  };
}

const effective = (row: AdminProductRow) => row.salePrice ?? row.price;

const SORTERS: Record<AdminProductSort, (a: AdminProductRow, b: AdminProductRow) => number> = {
  name: (a, b) => a.name.localeCompare(b.name, "vi") || a.id.localeCompare(b.id),
  "price-asc": (a, b) => effective(a) - effective(b) || a.id.localeCompare(b.id),
  "price-desc": (a, b) => effective(b) - effective(a) || a.id.localeCompare(b.id),
  newest: (a, b) => b.createdAt.localeCompare(a.createdAt) || b.id.localeCompare(a.id),
};

/**
 * The product list for the admin screen: every product, hidden ones included, filtered by text (name, brand, product
 * SKU or a variant SKU), category, visibility and stock status, then sorted and paged. Stock is reservation-aware.
 */
export async function listProductsAdmin(query: AdminProductQuery = {}): Promise<AdminProductPage> {
  const { db } = readAccess();
  const view = getCatalogView();
  const skus = inventorySkus(db, view.products);
  const terms = query.q ? foldText(query.q).split(" ").filter(Boolean) : [];
  const rows = view.products
    .filter((p) => {
      if (terms.length === 0) return true;
      const text = foldText([p.name, p.brand, p.sku, ...(p.variants ?? []).map((v) => v.sku)].join(" "));
      return terms.every((t) => text.includes(t));
    })
    .map((p) => toRow(view, db, skus, p))
    .filter((row) => {
      if (query.categoryId && row.categoryId !== query.categoryId) return false;
      if (query.subcategoryId && row.subcategoryId !== query.subcategoryId) return false;
      if (query.visibility === "visible" && !row.listed) return false;
      if (query.visibility === "hidden" && row.listed) return false;
      if (query.stock && row.stockStatus !== query.stock) return false;
      return true;
    })
    .sort(SORTERS[query.sort ?? "newest"]);
  const { offset = 0, limit = DEFAULT_LIMIT } = query;
  return { items: rows.slice(offset, offset + limit), total: rows.length };
}

function toAdminProduct(view: CatalogView, db: MockDb, product: Product): AdminProduct {
  const ids = categoryIdsOf(view, product);
  const listed = view.isVisible(product.id);
  const skus = inventorySkus(db, [product]);
  const onHandOf = (variantSku?: string) => skus.find((s) => s.variantSku === variantSku)?.onHand ?? 0;
  const variants: AdminVariant[] = (product.variants ?? []).map((v) => ({
    sku: v.sku,
    options: { ...v.options },
    price: v.price,
    ...(v.salePrice !== undefined && v.salePrice < v.price ? { salePrice: v.salePrice } : {}),
    active: v.active !== false,
    onHand: onHandOf(v.sku),
    ...(v.imageIndex !== undefined ? { imageIndex: v.imageIndex } : {}),
    usage: { orders: ordersWith(db, product.id, v.sku).length, reserved: holdsOn(db, product.id, v.sku).units },
  }));
  return {
    id: product.id,
    sku: product.sku,
    slug: product.slug,
    name: product.name,
    brand: product.brand,
    ...ids,
    shortDescription: product.shortDescription ?? "",
    description: product.description,
    specs: product.specs.map((s) => ({ ...s })),
    images: product.images.map((i) => ({ ...i })),
    price: product.price,
    ...(product.salePrice !== undefined && product.salePrice < product.price ? { salePrice: product.salePrice } : {}),
    variants,
    onHand: variants.length > 0 ? variants.reduce((sum, v) => sum + v.onHand, 0) : onHandOf(undefined),
    hidden: product.hidden === true,
    listed,
    hiddenByCategory: product.hidden !== true && !listed,
    createdAt: product.createdAt,
    usage: { orders: ordersWith(db, product.id).length },
    reservations: holdsOn(db, product.id),
  };
}

/** One product for the edit form, with how many orders and holds contain it and each variant. Rejects an unknown id with `VALIDATION_FAILED`. */
export async function getProductAdmin(id: string): Promise<AdminProduct> {
  const { db } = readAccess();
  const view = getCatalogView();
  const product = view.productById.get(id);
  if (!product) throw notFound();
  return toAdminProduct(view, db, product);
}

/** A product SKU nobody uses yet (`SP-00041`), to prefill the create form. */
export async function suggestProductSku(): Promise<string> {
  readAccess();
  const taken = allSkus(getCatalogView());
  for (let n = getCatalogView().products.length + 1; n < 1_000_000; n += 1) {
    const candidate = `SP-${String(n).padStart(5, "0")}`;
    if (!taken.has(candidate)) return candidate;
  }
  return "SP-00001";
}

// ---------------------------------------------------------------- writing

/** Every SKU in the catalog (products and variants), optionally leaving one product out. */
function allSkus(view: CatalogView, exceptProductId?: string): Set<string> {
  const skus = new Set<string>();
  for (const p of view.products) {
    if (p.id === exceptProductId) continue;
    skus.add(normalizeSku(p.sku));
    for (const v of p.variants ?? []) skus.add(normalizeSku(v.sku));
  }
  return skus;
}

const PATCH_KEYS = ["slug", "name", "brand", "categorySlug", "subcategorySlug", "shortDescription", "description", "specs", "images", "variants", "price", "salePrice", "stock", "hidden"] as const;

/** Writes a changed product: an added product is replaced in place, a seed product gets a patch over the seed. */
function saveProduct(doc: CatalogDoc, next: Product): void {
  const index = doc.added.findIndex((p) => p.id === next.id);
  if (index >= 0) {
    doc.added[index] = next;
    return;
  }
  const patch: Record<string, unknown> = {};
  for (const key of PATCH_KEYS) patch[key] = next[key] ?? null;
  doc.patches[next.id] = patch as ProductPatch;
}

/** Throws `SKU_TAKEN` / `SLUG_TAKEN` when the input collides with another product (hidden ones included). */
function checkUnique(view: CatalogView, input: ProductInput, sku: string, slug: string, productId?: string): void {
  const taken = allSkus(view, productId);
  const fields: Record<string, string> = {};
  if (taken.has(sku)) fields.sku = SKU_TAKEN_MESSAGE;
  (input.variants ?? []).forEach((v, i) => {
    const code = normalizeSku(v.sku);
    if (taken.has(code) || code === sku) fields[`variants.${i}.sku`] = SKU_TAKEN_MESSAGE;
  });
  if (Object.keys(fields).length > 0) throw commerceError("SKU_TAKEN", SKU_TAKEN_MESSAGE, { fields } satisfies ProductFieldErrors);
  if (view.products.some((p) => p.id !== productId && p.slug === slug)) {
    throw commerceError("SLUG_TAKEN", PRODUCT_SLUG_TAKEN_MESSAGE, { fields: { slug: PRODUCT_SLUG_TAKEN_MESSAGE } } satisfies ProductFieldErrors);
  }
}

function nextProductId(view: CatalogView): string {
  const highest = view.products.reduce((max, p) => Math.max(max, Number(p.id.slice(1)) || 0), 0);
  return `p${String(highest + 1).padStart(3, "0")}`;
}

/** The variants as stored: each one with a concrete price, its stock kept (existing) or taken from the input (new). */
function buildVariants(input: ProductInput, existing: Map<string, ProductVariant>): ProductVariant[] {
  return (input.variants ?? []).map((v: VariantInput) => {
    const sku = normalizeSku(v.sku);
    const before = existing.get(sku);
    const price = v.price ?? input.price;
    // A variant that sets its own price keeps its own sale price; one that inherits the price inherits the sale price too.
    const sale = v.price !== undefined ? v.salePrice : (v.salePrice ?? input.salePrice);
    const options = Object.fromEntries(Object.entries(v.options).map(([name, value]) => [cleanName(name), cleanName(value)]));
    const imageIndex = v.imageIndex !== undefined && Number.isInteger(v.imageIndex) && v.imageIndex >= 0 && v.imageIndex < input.images.length ? v.imageIndex : undefined;
    return {
      sku,
      options,
      price,
      ...(sale !== undefined && sale < price ? { salePrice: sale } : {}),
      stock: before ? before.stock : (v.stock ?? 0),
      ...(imageIndex !== undefined ? { imageIndex } : {}),
      ...(v.active === false ? { active: false } : {}),
    };
  });
}

function buildProduct(input: ProductInput, base: Pick<Product, "id" | "sku" | "createdAt" | "soldCount"> & Partial<Product>, variants: ProductVariant[], stock: number): Product {
  const slug = productSlug(input);
  const brand = cleanName(input.brand);
  const specs = [{ label: BRAND_SPEC_LABEL, value: brand }, ...cleanSpecs(input.specs).filter((s) => foldText(s.label) !== foldText(BRAND_SPEC_LABEL))];
  const cheapest = variants.length > 0 ? cheapestPrice(variants) : undefined;
  const price = cheapest?.price ?? input.price;
  const salePrice = cheapest ? cheapest.salePrice : input.salePrice;
  const shortDescription = cleanText(input.shortDescription ?? "");
  const next: Product = {
    ...base,
    slug,
    name: cleanName(input.name),
    brand,
    categorySlug: input.categoryId,
    subcategorySlug: input.subcategoryId,
    images: input.images.map((i) => ({ alt: cleanName(i.alt), ...(i.url?.trim() ? { url: i.url.trim() } : {}) })),
    description: cleanText(input.description),
    specs,
    price,
    soldCount: base.soldCount,
    stock,
  };
  if (shortDescription) next.shortDescription = shortDescription;
  else delete next.shortDescription;
  if (salePrice !== undefined && salePrice < price) next.salePrice = salePrice;
  else delete next.salePrice;
  if (variants.length > 0) next.variants = variants;
  else delete next.variants;
  return next;
}

function movementsFor(doc: CatalogDoc, product: Product, lines: Array<{ sku: string; variantSku?: string; quantity: number }>, atMs: number, by: string): void {
  const made: StockMovement[] = [];
  for (const line of lines) {
    if (line.quantity <= 0) continue;
    made.push({
      id: `m${(doc.movements?.length ?? 0) + made.length + 1}`,
      at: new Date(atMs).toISOString(),
      productId: product.id,
      sku: line.sku,
      ...(line.variantSku ? { variantSku: line.variantSku } : {}),
      before: 0,
      after: line.quantity,
      delta: line.quantity,
      reason: "INITIAL",
      by,
    });
  }
  if (made.length > 0) doc.movements = [...(doc.movements ?? []), ...made];
}

/**
 * Adds a product. The SKU, the slug (generated from the name when empty), the variants' SKUs and the initial on-hand
 * are all fixed here; every stock line that starts above zero gets a "Khởi tạo" movement. New products are visible.
 * Needs `products.manage`.
 */
export async function createProduct(input: ProductInput): Promise<AdminProduct> {
  const { db, nowMs, staff } = writeAccess();
  const doc = readCatalogDoc();
  const view = getCatalogView();
  const fields = validateProductInput(input, doc.categories);
  const skuError = validateSku(input.sku);
  if (skuError) fields.sku = skuError;
  if (Object.keys(fields).length > 0) throw validationError(fields);
  const sku = normalizeSku(input.sku ?? "");
  checkUnique(view, input, sku, productSlug(input));

  const variants = buildVariants(input, new Map());
  const stock = variants.length > 0 ? variants.reduce((sum, v) => sum + v.stock, 0) : (input.stock ?? 0);
  const product = buildProduct(input, { id: nextProductId(view), sku, createdAt: vietnamDate(nowMs), soldCount: 0 }, variants, stock);
  doc.added.push(product);
  movementsFor(doc, product, variants.length > 0 ? variants.map((v) => ({ sku: v.sku, variantSku: v.sku, quantity: v.stock })) : [{ sku, quantity: stock }], nowMs, staff.name);
  writeCatalogDoc(doc);
  const fresh = getCatalogView();
  return toAdminProduct(fresh, db, fresh.productById.get(product.id)!);
}

/**
 * Saves the whole form of an existing product. The product SKU and the existing variants' SKUs never change; a variant
 * missing from the input is removed, which is refused when orders or holds contain it (deactivate instead). New variants
 * take their initial on-hand from the input. Orders and their price snapshots are never touched. Needs `products.manage`.
 */
export async function updateProduct(id: string, input: ProductInput): Promise<AdminProduct> {
  const { db, nowMs, staff } = writeAccess();
  const doc = readCatalogDoc();
  const view = getCatalogView();
  const existing = view.productById.get(id);
  if (!existing) throw notFound();

  const fields = validateProductInput(input, doc.categories);
  if (input.sku !== undefined && normalizeSku(input.sku) !== normalizeSku(existing.sku)) fields.sku = "Mã SKU không đổi được sau khi tạo sản phẩm.";
  const before = new Map((existing.variants ?? []).map((v) => [v.sku, v]));
  const kept = new Set((input.variants ?? []).map((v) => normalizeSku(v.sku)));
  const removed = [...before.keys()].filter((sku) => !kept.has(sku));
  const inUse = removed.filter((sku) => ordersWith(db, id, sku).length > 0);
  if (inUse.length > 0) fields.variants = `Phân loại ${inUse.join(", ")} đã có trong đơn hàng nên không thể xóa. Hãy tắt phân loại đó thay vì xóa.`;
  const hadVariants = before.size > 0;
  const hasVariants = (input.variants?.length ?? 0) > 0;
  if (hadVariants !== hasVariants && ordersWith(db, id).length > 0 && !fields.variants) {
    fields.variants = "Sản phẩm đã có trong đơn hàng nên không thể chuyển giữa có và không có phân loại. Hãy tắt phân loại thay vì xóa.";
  }
  if (Object.keys(fields).length > 0) throw validationError(fields, inUse.length > 0 ? { variantsInUse: inUse } : undefined);
  checkUnique(view, input, normalizeSku(existing.sku), productSlug(input), id);

  const variants = buildVariants(input, before);
  const stock = hasVariants ? variants.reduce((sum, v) => sum + v.stock, 0) : hadVariants ? (input.stock ?? [...before.values()].reduce((sum, v) => sum + v.stock, 0)) : existing.stock;
  const { variants: _variants, salePrice: _sale, shortDescription: _short, ...base } = existing;
  void _variants;
  void _sale;
  void _short;
  const next = buildProduct(input, base, variants, stock);

  // Stock lines that did not exist before: new variants, or the product's own line after its variants went away.
  const lines = hasVariants
    ? variants.filter((v) => !before.has(v.sku)).map((v) => ({ sku: v.sku, variantSku: v.sku, quantity: v.stock }))
    : hadVariants
      ? [{ sku: existing.sku, quantity: stock }]
      : [];
  saveProduct(doc, next);
  movementsFor(doc, next, lines, nowMs, staff.name);
  writeCatalogDoc(doc);
  const fresh = getCatalogView();
  return toAdminProduct(fresh, db, fresh.productById.get(id)!);
}

/**
 * Hides a product from the storefront (listing, search, facets, detail, related) or shows it again. Never deletes.
 * Carts holding it read the line as unavailable and new orders are refused; existing orders and holds are unaffected.
 * Needs `products.manage`.
 */
export async function setProductVisibility(id: string, hidden: boolean): Promise<AdminProduct> {
  const { db } = writeAccess();
  const doc = readCatalogDoc();
  const view = getCatalogView();
  const existing = view.productById.get(id);
  if (!existing) throw notFound();
  const next: Product = { ...existing };
  if (hidden) next.hidden = true;
  else delete next.hidden;
  // Keep the category reference at rest (ids), not the view's current slugs.
  const ids = categoryIdsOf(view, existing);
  next.categorySlug = ids.categoryId;
  next.subcategorySlug = ids.subcategoryId;
  saveProduct(doc, next);
  writeCatalogDoc(doc);
  const fresh = getCatalogView();
  return toAdminProduct(fresh, db, fresh.productById.get(id)!);
}

/** True for a product of the seed (its edits are patches), false for one staff created. Exposed for tests. */
export const isSeedProduct = (id: string): boolean => PRODUCTS.some((p) => p.id === id);
