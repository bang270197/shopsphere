import type { Product, ProductVariant } from "@/lib/models/catalog";
import { getAvailableUnits } from "@/lib/api/availability";
import { getStockStatus } from "@/lib/stock";
import { MAX_LINE_QUANTITY, lineKey, type CartLine, type CartLineRef } from "./cartStore";

/** Why a cart line cannot be bought right now. */
export type LineIssue = "PRODUCT_NOT_FOUND" | "VARIANT_NOT_FOUND" | "OUT_OF_STOCK";

/** A stored cart line joined with the catalog at render time (prices and stock are never stored). */
export interface ResolvedLine {
  key: string;
  ref: CartLineRef;
  product?: Product;
  variant?: ProductVariant;
  /** Quantity as stored. */
  storedQuantity: number;
  /** Quantity that counts: the stored one, held back to `maxQuantity` when stock has dropped. 0 for unavailable lines. */
  quantity: number;
  /** Units the customer can buy now (0 for unavailable lines). */
  available: number;
  /** Highest quantity the stepper allows: min(available, 99). */
  maxQuantity: number;
  /** List price per unit, when the product still exists. */
  price?: number;
  salePrice?: number;
  /** Price per unit the customer pays (đơn giá). */
  unitPrice?: number;
  /** unitPrice x quantity (thành tiền); 0 for unavailable lines. */
  lineTotal: number;
  issue?: LineIssue;
  /** True when the stored quantity exceeds what can be bought and was reduced for display and totals. */
  adjusted: boolean;
}

/**
 * Units a customer can buy of a product or variant: `onHand - active reservations` (ticket 0010),
 * read from the mock inventory overlay. THE single seam for cart limits: every cart limit and label
 * follows from it.
 */
export function availableUnits(product: Product, variant?: ProductVariant): number {
  return getAvailableUnits(product, variant?.sku);
}

/** Joins one stored line with its catalog product. Pure. */
export function resolveLine(line: CartLine, product: Product | undefined): ResolvedLine {
  const ref: CartLineRef = { productId: line.productId, ...(line.variantSku ? { variantSku: line.variantSku } : {}) };
  const base = { key: lineKey(line), ref, storedQuantity: line.quantity, quantity: 0, available: 0, maxQuantity: 0, lineTotal: 0, adjusted: false };
  if (!product) return { ...base, issue: "PRODUCT_NOT_FOUND" };

  const variant = line.variantSku ? product.variants?.find((v) => v.sku === line.variantSku) : undefined;
  const needsVariant = (product.variants?.length ?? 0) > 0;
  // A product with variants needs a matching variant; one without must not carry a variant SKU.
  if (needsVariant ? !variant : line.variantSku !== undefined) return { ...base, product, issue: "VARIANT_NOT_FOUND" };
  const priced = variant ?? product;

  const price = priced.price;
  const salePrice = priced.salePrice !== undefined && priced.salePrice < price ? priced.salePrice : undefined;
  const available = availableUnits(product, variant);
  const unitPrice = salePrice ?? price;
  const priceFields = { product, variant, price, salePrice, unitPrice };
  if (getStockStatus(available) === "OUT_OF_STOCK") return { ...base, ...priceFields, issue: "OUT_OF_STOCK" };

  const maxQuantity = Math.min(available, MAX_LINE_QUANTITY);
  const quantity = Math.min(line.quantity, maxQuantity);
  return { ...base, ...priceFields, quantity, available, maxQuantity, lineTotal: unitPrice * quantity, adjusted: quantity !== line.quantity };
}

/** Joins every stored line with the given catalog products (matched by id). */
export function resolveLines(lines: CartLine[], products: Product[]): ResolvedLine[] {
  const byId = new Map(products.map((p) => [p.id, p]));
  return lines.map((l) => resolveLine(l, byId.get(l.productId)));
}

export interface CartSummary {
  /** Total units in valid lines (the header badge and "N sản phẩm"). */
  itemCount: number;
  /** Provisional subtotal in VND (integer): sum of line totals of valid lines. */
  subtotal: number;
  /** Lines that cannot be bought; they are excluded from the subtotal and block checkout. */
  blockingCount: number;
  /** At least one valid line and nothing blocking. */
  canCheckout: boolean;
}

export function summarize(lines: ResolvedLine[]): CartSummary {
  const valid = lines.filter((l) => !l.issue);
  const blockingCount = lines.length - valid.length;
  return {
    itemCount: valid.reduce((sum, l) => sum + l.quantity, 0),
    subtotal: valid.reduce((sum, l) => sum + l.lineTotal, 0),
    blockingCount,
    canCheckout: valid.length > 0 && blockingCount === 0,
  };
}
