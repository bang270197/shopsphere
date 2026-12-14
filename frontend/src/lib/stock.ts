/** The one source of truth for stock statuses. Customer wording lives in `lib/labels/vi.ts`. */
export type StockStatus = "IN_STOCK" | "LOW_STOCK" | "OUT_OF_STOCK";

/** Below this many available units (and above 0) a product is LOW_STOCK. */
export const LOW_STOCK_THRESHOLD = 5;

/**
 * Status for the units a customer can buy. `available` is the stock today; later tickets
 * (reservations) will pass stock minus reserved units, so callers keep the argument name.
 */
export function getStockStatus(available: number): StockStatus {
  if (available <= 0) return "OUT_OF_STOCK";
  return available < LOW_STOCK_THRESHOLD ? "LOW_STOCK" : "IN_STOCK";
}
