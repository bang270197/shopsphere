"use client";

import { useCallback, useEffect, useState } from "react";
import { useDbSnapshot } from "@/features/order/useMockDb";
import { getDashboardStats, isCommerceError } from "@/lib/api";
import type { DashboardStats } from "@/lib/models/admin";

export type DashboardLoad =
  | { status: "loading" }
  | { status: "forbidden" }
  | { status: "error"; retry: () => void }
  | { status: "ready"; stats: DashboardStats };

/** Reads the dashboard figures through the permission-checked adapter and re-reads whenever the mock database changes. */
export function useDashboard(): DashboardLoad {
  const snapshot = useDbSnapshot();
  const [state, setState] = useState<DashboardLoad>({ status: "loading" });
  const [tick, setTick] = useState(0);
  const retry = useCallback(() => setTick((t) => t + 1), []);

  useEffect(() => {
    let cancelled = false;
    getDashboardStats().then(
      (stats) => !cancelled && setState({ status: "ready", stats }),
      (error: unknown) => {
        if (cancelled) return;
        setState(isCommerceError(error, "FORBIDDEN") || isCommerceError(error, "UNAUTHENTICATED") ? { status: "forbidden" } : { status: "error", retry });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [snapshot, tick, retry]);

  return state;
}
