import type { Product } from "../models/catalog";
import { getCatalogView } from "./catalogStore";
import { setStorage } from "./storageSeam";

/**
 * The mock adapter's three injectable seams: the clock, the persistence and the catalog.
 * Production code uses the defaults; tests inject a fake clock, an in-memory store and prices.
 */

/** Milliseconds since the epoch. The default is the wall clock. */
export type Clock = () => number;

let clock: Clock | null = null;

/** Current time in ms; the single place the adapter reads the time. */
export function now(): number {
  return clock ? clock() : Date.now();
}

/** Injects a clock (tests); `null` restores the wall clock. */
export function setClock(next: Clock | null): void {
  clock = next;
}

export { getStorage, setStorage, type MockStorage } from "./storageSeam";

let demoSeed = true;

/** Whether a fresh mock database gets the demo order history (ticket 0013). Tests turn it off (testkit) unless they test the list. */
export function setDemoSeed(enabled: boolean): void {
  demoSeed = enabled;
}

export function isDemoSeedEnabled(): boolean {
  return demoSeed;
}

export interface CatalogReader {
  /** Any product, listed or not: existing orders and reservations keep resolving their products. */
  getProduct(id: string): Product | undefined;
  /** Whether the storefront lists the product (not hidden, in a visible category). Absent means "yes"; new orders refuse the others. */
  isListed?(id: string): boolean;
}

const defaultCatalog: CatalogReader = {
  getProduct: (id) => getCatalogView().productById.get(id),
  isListed: (id) => getCatalogView().isVisible(id),
};
let catalog: CatalogReader = defaultCatalog;

/** Injects the catalog the adapter prices from (tests change a price); `null` restores the mock catalog. */
export function setCatalog(next: CatalogReader | null): void {
  catalog = next ?? defaultCatalog;
}

export function getCatalog(): CatalogReader {
  return catalog;
}

/** Restores every seam to its default. */
export function resetRuntime(): void {
  clock = null;
  setStorage(null);
  catalog = defaultCatalog;
  demoSeed = true;
}
