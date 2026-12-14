"use client";

import { useCallback, useEffect, useState } from "react";
import { useCatalogSnapshot } from "@/features/catalog/useCatalog";
import { isCommerceError, listCategoriesAdmin } from "@/lib/api";
import type { AdminCategory } from "@/lib/models/admin";

export type CategoryTreeLoad =
  | { status: "loading" }
  | { status: "forbidden" }
  | { status: "error" }
  | { status: "ready"; tree: AdminCategory[] };

/**
 * The category tree through the permission-checked adapter. It re-reads whenever the stored catalog changes (this tab
 * after a save, or another tab), so what staff see is never older than what the storefront shows.
 */
export function useCategoryTree(): CategoryTreeLoad & { reload: () => void } {
  const snapshot = useCatalogSnapshot();
  const [state, setState] = useState<CategoryTreeLoad>({ status: "loading" });
  const [tick, setTick] = useState(0);
  const reload = useCallback(() => setTick((t) => t + 1), []);

  useEffect(() => {
    let cancelled = false;
    listCategoriesAdmin().then(
      (tree) => !cancelled && setState({ status: "ready", tree }),
      (error: unknown) => {
        if (cancelled) return;
        setState(isCommerceError(error, "FORBIDDEN") || isCommerceError(error, "UNAUTHENTICATED") ? { status: "forbidden" } : { status: "error" });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [snapshot, tick]);

  return { ...state, reload };
}
