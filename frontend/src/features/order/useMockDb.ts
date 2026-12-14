"use client";

import { useMemo, useSyncExternalStore } from "react";
import { withAvailability } from "@/lib/api/availability";
import { getDbSnapshot, subscribeDb } from "@/lib/api/mockDb";
import type { Product } from "@/lib/models/catalog";

/**
 * Raw mock-database document: changes whenever an order, hold, shipment, session or address changes.
 * Empty on the server and during hydration, so a component that derives from it renders the same
 * markup as the server first and then updates.
 */
export function useDbSnapshot(): string {
  return useSyncExternalStore(subscribeDb, getDbSnapshot, () => "");
}

/** The product with reservation-aware stock (see `withAvailability`); the catalog product itself until the overlay is known. */
export function useAvailableProduct(product: Product): Product {
  const snapshot = useDbSnapshot();
  return useMemo(() => (snapshot === "" ? product : withAvailability(product)), [product, snapshot]);
}
