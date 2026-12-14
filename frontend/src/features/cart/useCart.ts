"use client";

import { useEffect, useMemo, useState, useSyncExternalStore } from "react";
import { getProductsByIds } from "@/lib/api";
import type { Product } from "@/lib/models/catalog";
import { resolveLines, summarize, type CartSummary, type ResolvedLine } from "./cartLines";
import { useCatalogSnapshot } from "@/features/catalog/useCatalog";
import { useDbSnapshot } from "@/features/order/useMockDb";
import { getCartSnapshot, parseCart, subscribeCart, type CartLine } from "./cartStore";

export interface UseCart {
  /** "loading" until the browser cart is read and its products are fetched (server render and first paint). */
  status: "loading" | "ready";
  /** Stored lines (empty while loading). */
  stored: CartLine[];
  lines: ResolvedLine[];
  summary: CartSummary;
}

const EMPTY: CartSummary = { itemCount: 0, subtotal: 0, blockingCount: 0, canCheckout: false };

/**
 * The cart joined with the catalog. Reads localStorage through `useSyncExternalStore`, so it is
 * empty/"loading" on the server and the first client render (no hydration mismatch), and follows
 * changes made in this tab and, via the `storage` event, in other tabs.
 */
export function useCart(): UseCart {
  const raw = useSyncExternalStore(subscribeCart, getCartSnapshot, () => null);
  // Reservations and shipments change what is available, so the cart re-resolves when the mock database changes.
  const dbSnapshot = useDbSnapshot();
  const stored = useMemo(() => (raw === null ? [] : parseCart(raw)), [raw]);
  const ids = useMemo(() => [...new Set(stored.map((l) => l.productId))].sort(), [stored]);
  const idsKey = ids.join(",");
  const [loaded, setLoaded] = useState<{ asked: Set<string>; products: Product[] }>({ asked: new Set(), products: [] });
  // Staff can hide a category or product (0018): the lines are looked up again, and a product that is gone reads as unavailable.
  const catalogSnapshot = useCatalogSnapshot();

  useEffect(() => {
    if (idsKey === "") return;
    let cancelled = false;
    const asked = idsKey.split(",");
    getProductsByIds(asked).then((products) => {
      if (cancelled) return;
      setLoaded((prev) => ({
        asked: new Set([...prev.asked, ...asked]),
        products: [...prev.products.filter((p) => !asked.includes(p.id)), ...products],
      }));
    });
    return () => {
      cancelled = true;
    };
  }, [idsKey, catalogSnapshot]);

  const ready = raw !== null && ids.every((id) => loaded.asked.has(id));
  // eslint-disable-next-line react-hooks/exhaustive-deps -- dbSnapshot is the invalidation signal for the stock overlay read inside resolveLines
  const lines = useMemo(() => (ready ? resolveLines(stored, loaded.products) : []), [ready, stored, loaded.products, dbSnapshot]);
  const summary = useMemo(() => (ready ? summarize(lines) : EMPTY), [ready, lines]);
  return { status: ready ? "ready" : "loading", stored, lines, summary };
}
