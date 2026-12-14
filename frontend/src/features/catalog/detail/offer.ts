import type { Product, ProductVariant } from "@/lib/models/catalog";
import { STOCK_STATUS_LABEL } from "@/lib/labels/vi";

/** Most units of one line a shopper can pick at once. */
export const MAX_PURCHASE_QUANTITY = 10;

/** Chosen value per option name, e.g. { "Màu sắc": "Bạc" }. Partial until every option is picked. */
export type Selection = Record<string, string>;

export interface OptionGroup {
  name: string;
  values: string[];
}

/** What the shopper would buy right now: the chosen variant, or the product itself when it has none. */
export interface Offer {
  sku: string;
  price: number;
  salePrice?: number;
  stock: number;
  imageIndex?: number;
  /** False while a product with variants still lacks a complete choice. */
  complete: boolean;
}

/** Option groups in the order they first appear in the variant list. */
export function optionGroups(product: Product): OptionGroup[] {
  const groups = new Map<string, string[]>();
  for (const v of product.variants ?? []) {
    for (const [name, value] of Object.entries(v.options)) {
      const values = groups.get(name) ?? [];
      if (!values.includes(value)) values.push(value);
      groups.set(name, values);
    }
  }
  return [...groups].map(([name, values]) => ({ name, values }));
}

/** Names of the options still without a choice. */
export function missingOptions(product: Product, selection: Selection): string[] {
  return optionGroups(product)
    .map((g) => g.name)
    .filter((name) => selection[name] === undefined);
}

/** The variant matching every option of the selection, once the selection is complete. */
export function findVariant(product: Product, selection: Selection): ProductVariant | undefined {
  const groups = optionGroups(product);
  if (groups.length === 0 || groups.some((g) => selection[g.name] === undefined)) return undefined;
  return product.variants?.find((v) => groups.every((g) => v.options[g.name] === selection[g.name]));
}

/**
 * Whether picking `value` for option `name` can still lead to a purchasable variant, given the
 * other choices already made. False when the combination does not exist or is sold out.
 */
export function isOptionAvailable(product: Product, selection: Selection, name: string, value: string): boolean {
  return (product.variants ?? []).some(
    (v) =>
      v.stock > 0 &&
      v.options[name] === value &&
      Object.entries(selection).every(([other, chosen]) => other === name || v.options[other] === chosen),
  );
}

/** Why an option is disabled: the combination is sold out, or does not exist. */
export function optionUnavailableReason(product: Product, selection: Selection, name: string, value: string): string {
  const exists = (product.variants ?? []).some(
    (v) =>
      v.options[name] === value &&
      Object.entries(selection).every(([other, chosen]) => other === name || v.options[other] === chosen),
  );
  return exists ? STOCK_STATUS_LABEL.OUT_OF_STOCK : "Không có phân loại này";
}

/** Current price, SKU and stock: the variant's when complete; otherwise the product's own (cheapest variant). */
export function resolveOffer(product: Product, selection: Selection): Offer {
  if (!product.variants?.length) {
    return { sku: product.sku, price: product.price, salePrice: product.salePrice, stock: product.stock, complete: true };
  }
  const variant = findVariant(product, selection);
  if (!variant) {
    return { sku: product.sku, price: product.price, salePrice: product.salePrice, stock: product.stock, complete: false };
  }
  return {
    sku: variant.sku,
    price: variant.price,
    salePrice: variant.salePrice,
    stock: variant.stock,
    imageIndex: variant.imageIndex,
    complete: true,
  };
}

/** Cheapest and dearest effective price across variants; null when prices do not differ. */
export function variantPriceRange(product: Product): { min: number; max: number } | null {
  const prices = (product.variants ?? []).map((v) => v.salePrice ?? v.price);
  if (prices.length === 0) return null;
  const min = Math.min(...prices);
  const max = Math.max(...prices);
  return min === max ? null : { min, max };
}

/** Highest quantity the stepper allows: never above stock, never above the per-line cap. */
export function maxQuantity(stock: number): number {
  return Math.max(0, Math.min(stock, MAX_PURCHASE_QUANTITY));
}

/** Keeps a quantity within 1..max (or 1 when nothing is available). Non-numbers become 1. */
export function clampQuantity(value: number, stock: number): number {
  const max = maxQuantity(stock);
  if (!Number.isFinite(value)) return 1;
  return Math.max(1, Math.min(Math.trunc(value), Math.max(1, max)));
}
