"use client";

import { useCallback, useEffect, useState } from "react";
import { useCatalogSnapshot } from "@/features/catalog/useCatalog";
import { useDbSnapshot } from "@/features/order/useMockDb";
import { isCommerceError } from "@/lib/api";

/** What an admin read is doing: loading, refused (no permission or no session), failed, missing, or ready with data. */
export type Load<T> = { status: "loading" } | { status: "forbidden" } | { status: "error" } | { status: "missing" } | { status: "ready"; data: T };

function failed<T>(error: unknown): Load<T> {
  if (isCommerceError(error, "FORBIDDEN") || isCommerceError(error, "UNAUTHENTICATED")) return { status: "forbidden" };
  if (isCommerceError(error, "VALIDATION_FAILED") || isCommerceError(error, "ORDER_NOT_FOUND")) return { status: "missing" };
  return { status: "error" };
}

/**
 * Reads through the permission-checked adapter and again whenever the stored catalog or the mock database changes (this
 * tab after a save or an order, or another tab), so a screen is never older than what the storefront shows. The previous
 * result stays on screen while a new one loads.
 */
export function useAdminRead<T>(read: () => Promise<T>, key: string): Load<T> & { reload: () => void } {
  const catalog = useCatalogSnapshot();
  const db = useDbSnapshot();
  const [state, setState] = useState<Load<T>>({ status: "loading" });
  const [tick, setTick] = useState(0);
  const reload = useCallback(() => setTick((t) => t + 1), []);

  useEffect(() => {
    let cancelled = false;
    read().then(
      (data) => !cancelled && setState({ status: "ready", data }),
      (error: unknown) => !cancelled && setState(failed(error)),
    );
    return () => {
      cancelled = true;
    };
    // `read` is rebuilt every render; `key` says when it would read something else.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, catalog, db, tick]);

  return { ...state, reload };
}
