"use client";

import { useSyncExternalStore } from "react";
import { useHydrated } from "@/components/useHydrated";
import { useDbSnapshot } from "@/features/order/useMockDb";
import { getCatalogSnapshot, runSeedOnly, subscribeCatalog } from "@/lib/api/catalogStore";

/**
 * Raw stored catalog document (empty when the seed is in use, and always empty on the server and during hydration).
 * It changes whenever staff change the catalog in this tab or, through the `storage` event, in another one.
 */
export function useCatalogSnapshot(): string {
  return useSyncExternalStore(subscribeCatalog, getCatalogSnapshot, () => "");
}

/**
 * Reads the storefront catalog the way a hydrated browser sees it. The server has no `localStorage`, so it renders the
 * seed; the first client render must match that HTML, so until hydration `compute` runs against the seed and the
 * database is empty (see `runSeedOnly`). Right after hydration, and again whenever the catalog or the mock database
 * changes, `compute` runs against what staff saved. `compute` must be a pure read of the adapter's `...Sync` functions.
 * This is the trade-off of a mock backend that lives in the browser: pages are still server-rendered and static-safe,
 * but a saved change shows after hydration, not in the first HTML.
 */
export function useCatalogData<T>(compute: () => T): T {
  const hydrated = useHydrated();
  // Change signals: the values themselves are read through the adapter inside `compute`.
  useCatalogSnapshot();
  useDbSnapshot();
  return hydrated ? compute() : runSeedOnly(compute);
}
