import type { InventorySku } from "../models/admin";
import type { Product } from "../models/catalog";
import type { MockDb } from "./mockDb";

/**
 * Stock arithmetic (pure). Physical stock (`onHand`) falls only when an order SHIPS. Until then the
 * quantity is held by a reservation, and what customers can buy is `available = onHand - reserved`.
 */

/** Identity of a stock-keeping unit: the product, or one of its variants. Same format as the cart line key. */
export function stockKey(productId: string, variantSku?: string): string {
  return variantSku ? `${productId}::${variantSku}` : productId;
}

/** Units on the shelf per the catalog, before any shipment. For a product with variants and no SKU, the sum of its variants. */
function catalogStock(product: Product, variantSku?: string): number {
  if (variantSku) return product.variants?.find((v) => v.sku === variantSku)?.stock ?? 0;
  return product.variants?.length ? product.variants.reduce((s, v) => s + v.stock, 0) : product.stock;
}

/** Units reserved by active holds for one stock key. */
export function reservedUnits(db: MockDb, key: string): number {
  let total = 0;
  for (const order of db.orders) {
    if (order.reservation !== "HELD") continue;
    for (const line of order.lines) if (stockKey(line.productId, line.variantSku) === key) total += line.quantity;
  }
  return total;
}

/** Physical units: the catalog figure minus everything already shipped. */
export function onHandUnits(db: MockDb, product: Product, variantSku?: string): number {
  if (!variantSku && product.variants?.length) {
    return product.variants.reduce((s, v) => s + onHandUnits(db, product, v.sku), 0);
  }
  return Math.max(0, catalogStock(product, variantSku) - (db.shipped[stockKey(product.id, variantSku)] ?? 0));
}

/** What a customer can buy now: onHand minus active reservations, never below 0. */
export function availableUnitsIn(db: MockDb, product: Product, variantSku?: string): number {
  if (!variantSku && product.variants?.length) {
    return product.variants.reduce((s, v) => s + availableUnitsIn(db, product, v.sku), 0);
  }
  return Math.max(0, onHandUnits(db, product, variantSku) - reservedUnits(db, stockKey(product.id, variantSku)));
}

/**
 * Every SKU's on-hand, reserved and available units (staff-side; the catalog's products and variants).
 * A product with variants is listed per variant, otherwise as one SKU. Staff-deactivated variants (0019) are skipped
 * unless `includeInactive`: the admin stock numbers and the dashboard count active SKUs only (0020).
 */
export function inventorySkus(db: MockDb, products: readonly Product[], { includeInactive = true }: { includeInactive?: boolean } = {}): InventorySku[] {
  const rows: InventorySku[] = [];
  for (const product of products) {
    const variants = includeInactive ? product.variants : product.variants?.filter((v) => v.active !== false);
    const units = product.variants?.length ? (variants ?? []).map((v) => ({ variantSku: v.sku as string | undefined, sku: v.sku })) : [{ variantSku: undefined, sku: product.sku }];
    for (const unit of units) {
      const onHand = onHandUnits(db, product, unit.variantSku);
      const reserved = reservedUnits(db, stockKey(product.id, unit.variantSku));
      rows.push({ productId: product.id, ...(unit.variantSku ? { variantSku: unit.variantSku } : {}), sku: unit.sku, onHand, reserved, available: Math.max(0, onHand - reserved) });
    }
  }
  return rows;
}
