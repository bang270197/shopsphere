import type { Product, ProductVariant } from "../models/catalog";
import { CURRENCY, type OrderLineInput, type PricedLine, type Quote } from "../models/order";
import { findCategory } from "./catalogStore";
import { commerceError } from "./commerceErrors";
import type { CatalogReader } from "./runtime";

/** Mock shipping rule: 30.000₫, free from 500.000₫ of goods. */
export const SHIPPING_FEE = 30_000;
export const FREE_SHIPPING_THRESHOLD = 500_000;
/** Most units of one line; same cap as the cart. */
export const MAX_LINE_QUANTITY = 99;
/** The shipping method every order starts with. */
export const DEFAULT_SHIPPING_METHOD = "Giao hàng tiêu chuẩn";

export function shippingFeeFor(subtotal: number): number {
  return subtotal >= FREE_SHIPPING_THRESHOLD ? 0 : SHIPPING_FEE;
}

/** Small deterministic hash (FNV-1a, 32 bit) used for the quote fingerprint and the snapshot seal. */
export function fingerprint(text: string): string {
  let h = 0x811c9dc5;
  for (let i = 0; i < text.length; i += 1) {
    h ^= text.charCodeAt(i);
    h = Math.imul(h, 0x01000193) >>> 0;
  }
  return h.toString(16).padStart(8, "0");
}

/** Reads only identity and quantity from a client line: any other field (such as a tampered `price`) is dropped here. */
export function pickLine(raw: OrderLineInput): OrderLineInput {
  const { productId, variantSku, quantity } = raw as unknown as Record<string, unknown>;
  if (typeof productId !== "string" || productId === "") throw commerceError("PRODUCT_NOT_FOUND", "Sản phẩm không hợp lệ.", { productId });
  if (variantSku !== undefined && typeof variantSku !== "string") throw commerceError("VARIANT_NOT_FOUND", "Phân loại không hợp lệ.", { productId, variantSku });
  if (typeof quantity !== "number" || !Number.isInteger(quantity) || quantity < 1 || quantity > MAX_LINE_QUANTITY) {
    throw commerceError("INVALID_QUANTITY", `Số lượng phải từ 1 đến ${MAX_LINE_QUANTITY}.`, { productId, quantity });
  }
  return { productId, ...(variantSku ? { variantSku } : {}), quantity };
}

/** Merges repeated lines of the same product/variant and keeps the first-seen order. */
export function normalizeLines(raw: OrderLineInput[]): OrderLineInput[] {
  if (!Array.isArray(raw) || raw.length === 0) throw commerceError("EMPTY_ORDER", "Đơn hàng chưa có sản phẩm nào.");
  const merged = new Map<string, OrderLineInput>();
  for (const item of raw) {
    const line = pickLine(item);
    const key = line.variantSku ? `${line.productId}::${line.variantSku}` : line.productId;
    const existing = merged.get(key);
    if (existing) {
      existing.quantity += line.quantity;
      if (existing.quantity > MAX_LINE_QUANTITY) throw commerceError("INVALID_QUANTITY", `Số lượng phải từ 1 đến ${MAX_LINE_QUANTITY}.`, { productId: line.productId, quantity: existing.quantity });
    } else merged.set(key, { ...line });
  }
  return [...merged.values()];
}

function priceLine(line: OrderLineInput, product: Product): PricedLine {
  const needsVariant = (product.variants?.length ?? 0) > 0;
  // A combination staff deactivated (0019) is no longer sold; orders already placed keep their snapshot.
  const variant: ProductVariant | undefined = line.variantSku ? product.variants?.find((v) => v.sku === line.variantSku && v.active !== false) : undefined;
  if (needsVariant ? !variant : line.variantSku !== undefined) {
    throw commerceError("VARIANT_NOT_FOUND", "Phân loại này không còn được bán.", { productId: product.id, variantSku: line.variantSku });
  }
  const source = variant ?? product;
  const listPrice = source.price;
  const sale = source.salePrice !== undefined && source.salePrice < listPrice ? source.salePrice : undefined;
  const unitPrice = sale ?? listPrice;
  if (!Number.isInteger(unitPrice) || unitPrice < 0) throw new Error(`Catalog price of ${product.id} is not an integer VND amount`);
  const category = findCategory(product.categorySlug);
  const image = product.images[variant?.imageIndex ?? 0] ?? product.images[0];
  return {
    productId: product.id,
    ...(variant ? { variantSku: variant.sku } : {}),
    sku: variant?.sku ?? product.sku,
    name: product.name,
    options: variant ? { ...variant.options } : {},
    thumbnail: { alt: image?.alt ?? product.name, ...(image?.url ? { url: image.url } : {}), tone: category?.tone ?? "slate", icon: category?.icon ?? "book" },
    listPrice,
    unitPrice,
    ...(sale !== undefined ? { salePriceApplied: sale } : {}),
    quantity: line.quantity,
    lineTotal: unitPrice * line.quantity,
  };
}

/**
 * Prices an order entirely from the catalog. Client input contributes only product, variant and
 * quantity. Throws typed errors for empty orders, bad quantities and unknown products or variants.
 */
export function buildQuote(rawLines: OrderLineInput[], catalog: CatalogReader, nowMs: number): Quote {
  const lines = normalizeLines(rawLines).map((line) => {
    const product = catalog.getProduct(line.productId);
    // A hidden product (or one in a hidden category) cannot be bought any more; orders already placed keep their snapshot.
    if (!product || catalog.isListed?.(product.id) === false) throw commerceError("PRODUCT_NOT_FOUND", "Sản phẩm này không còn được bán.", { productId: line.productId });
    return priceLine(line, product);
  });
  const subtotal = lines.reduce((sum, l) => sum + l.lineTotal, 0);
  const shippingFee = shippingFeeFor(subtotal);
  const discount = 0;
  const total = subtotal + shippingFee - discount;
  const quoteToken = fingerprint(JSON.stringify([lines.map((l) => [l.productId, l.variantSku ?? "", l.unitPrice, l.quantity]), shippingFee, discount, total]));
  return { lines, subtotal, shippingFee, discount, total, currency: CURRENCY, quotedAt: new Date(nowMs).toISOString(), quoteToken };
}
