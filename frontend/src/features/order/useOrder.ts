"use client";

import { useCallback, useEffect, useState } from "react";
import { useDbSnapshot } from "@/features/order/useMockDb";
import { removeOrderedLines } from "@/features/cart/cartStore";
import { claimCartClear, getOrder, isCommerceError } from "@/lib/api";
import { CART_CLEARING_STATUSES } from "@/lib/api/orderEngine";
import type { Order } from "@/lib/models/order";

export type OrderState =
  | { status: "loading" }
  | { status: "unauthenticated" }
  | { status: "not-found" }
  | { status: "error" }
  | { status: "ready"; order: Order; /** Re-reads the order now (e.g. when the hold countdown reaches zero). */ reload: () => void };

/** Time between re-reads while the asynchronous inventory check is running. */
export const POLL_MS = 400;

/**
 * Loads one of the signed-in customer's orders. Every read evaluates due transitions, so the page
 * moves on by itself: it re-reads while the stock check runs and whenever the mock database changes.
 */
export function useOrder(code: string): OrderState {
  const snapshot = useDbSnapshot();
  const [state, setState] = useState<OrderState>({ status: "loading" });
  const [tick, setTick] = useState(0);
  const reload = useCallback(() => setTick((t) => t + 1), []);
  const checking = state.status === "ready" && state.order.status === "PENDING_INVENTORY";

  useEffect(() => {
    let cancelled = false;
    getOrder(code).then(
      (order) => !cancelled && setState({ status: "ready", order, reload }),
      (error: unknown) => {
        if (cancelled) return;
        if (isCommerceError(error, "UNAUTHENTICATED")) setState({ status: "unauthenticated" });
        else if (isCommerceError(error, "ORDER_NOT_FOUND")) setState({ status: "not-found" });
        else setState({ status: "error" });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [code, snapshot, tick, reload]);

  // The order left the inventory check accepted: take its lines out of the cart, once per order (the claim is stored with the order).
  const claimable = state.status === "ready" && !state.order.cartCleared && CART_CLEARING_STATUSES.includes(state.order.status);
  useEffect(() => {
    if (!claimable) return;
    claimCartClear(code).then(
      (lines) => {
        if (lines) removeOrderedLines(lines);
      },
      () => undefined,
    );
  }, [claimable, code]);

  useEffect(() => {
    if (!checking) return;
    const timer = window.setInterval(() => setTick((t) => t + 1), POLL_MS);
    return () => window.clearInterval(timer);
  }, [checking]);

  return state;
}
