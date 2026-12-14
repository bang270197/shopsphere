import type { Product } from "../models/catalog";
import { availableUnitsIn } from "./inventory";
import { isSeedOnly } from "./catalogStore";
import { freshDb, readDb, type MockDb } from "./mockDb";
import { settle } from "./orderEngine";
import { getCatalog } from "./runtime";
import { currentTime } from "./transaction";

/**
 * Synchronous, reservation-aware stock reads for rendering. `available = onHand - active reservations`;
 * the catalog's `stock` is the shelf quantity before any shipment. The view applies due expiries
 * without persisting them (writing during render would be a side effect).
 */

let serverLike: MockDb | null = null;

function view(): MockDb {
  // A first client render that must match the server HTML (see `runSeedOnly`) sees the same empty database the server does.
  if (isSeedOnly()) return (serverLike ??= freshDb());
  const base = readDb();
  return settle(base, currentTime(base), getCatalog());
}

/** Units a customer can buy now for a product, or for one of its variants. */
export function getAvailableUnits(product: Product, variantSku?: string): number {
  return availableUnitsIn(view(), product, variantSku);
}

/**
 * A copy of the product whose `stock` figures (product and variants) are the available units, so the
 * existing screens and `getStockStatus` work unchanged. Returns the product itself when nothing is reserved or shipped.
 */
export function withAvailability(product: Product): Product {
  const db = view();
  if (db.orders.length === 0 && Object.keys(db.shipped).length === 0) return product;
  return {
    ...product,
    stock: availableUnitsIn(db, product),
    ...(product.variants ? { variants: product.variants.map((v) => ({ ...v, stock: availableUnitsIn(db, product, v.sku) })) } : {}),
  };
}
