"use client";

import { useEffect, useMemo, useState } from "react";
import { isCommerceError, listOrders } from "@/lib/api";
import { currentTime } from "@/lib/api/transaction";
import type { OrderListQuery, OrderListResult } from "@/lib/models/order";
import { useDbSnapshot } from "./useMockDb";

export type OrderListLoad =
  | { status: "loading" }
  | { status: "unauthenticated" }
  | { status: "error" }
  | {
      status: "ready";
      result: OrderListResult;
      /** True while a newer query is being read; the previous result stays on screen meanwhile. */
      stale: boolean;
    };

/**
 * Reads the signed-in customer's order list for a query and keeps it current: it re-reads when the mock database
 * changes and at the instant a held Mock Payment order lapses, so an order moves to "Đã hết hạn" by itself.
 */
export function useOrderList(query: OrderListQuery, enabled: boolean): OrderListLoad {
  const snapshot = useDbSnapshot();
  const key = JSON.stringify(query);
  const [tick, setTick] = useState(0);
  const [loaded, setLoaded] = useState<{ key: string; result: OrderListResult } | { key: string; failure: "unauthenticated" | "error" } | null>(null);

  useEffect(() => {
    if (!enabled) return;
    let cancelled = false;
    listOrders(JSON.parse(key) as OrderListQuery).then(
      (result) => !cancelled && setLoaded({ key, result }),
      (error: unknown) => !cancelled && setLoaded({ key, failure: isCommerceError(error, "UNAUTHENTICATED") ? "unauthenticated" : "error" }),
    );
    return () => {
      cancelled = true;
    };
  }, [key, snapshot, tick, enabled]);

  // The earliest hold among the orders on screen: re-read the moment it ends.
  const nextExpiry = useMemo(() => {
    if (!loaded || !("result" in loaded)) return undefined;
    const times = loaded.result.items.filter((o) => o.status === "PENDING_PAYMENT" && o.expiresAt).map((o) => Date.parse(o.expiresAt!));
    return times.length ? Math.min(...times) : undefined;
  }, [loaded]);
  useEffect(() => {
    if (nextExpiry === undefined) return;
    const timer = window.setTimeout(() => setTick((t) => t + 1), Math.min(Math.max(nextExpiry - currentTime(), 0) + 100, 2 ** 31 - 1));
    return () => window.clearTimeout(timer);
  }, [nextExpiry]);

  if (!enabled || !loaded) return { status: "loading" };
  if ("failure" in loaded) return { status: loaded.failure };
  return { status: "ready", result: loaded.result, stale: loaded.key !== key };
}
