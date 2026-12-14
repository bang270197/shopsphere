"use client";

import { usePathname } from "next/navigation";
import { useEffect, useMemo, useState, useSyncExternalStore } from "react";
import { useHydrated } from "@/components/useHydrated";
import { useDbSnapshot } from "@/features/order/useMockDb";
import { peekStaffAccess, type StaffAccess } from "@/lib/api/staff";
import { getStaffSessionSnapshot, subscribeStaffSession } from "@/lib/api/staffSession";
import { now } from "@/lib/api/runtime";

export interface UseStaff {
  /** "loading" on the server and during hydration; the session lives in browser storage. */
  status: "loading" | "ready";
  access: StaffAccess;
}

const SIGNED_OUT: StaffAccess = { staff: null };

/**
 * The signed-in staff member, re-validated against the account on every navigation (the pathname is a
 * dependency), whenever the stored accounts or session change, when the tab regains focus and at the expiry
 * instant. Deactivating an account or changing its permissions therefore takes effect without waiting for expiry.
 */
export function useStaff(): UseStaff {
  const hydrated = useHydrated();
  const dbSnapshot = useDbSnapshot();
  const sessionSnapshot = useSyncExternalStore(subscribeStaffSession, getStaffSessionSnapshot, () => "");
  const pathname = usePathname();
  const [tick, setTick] = useState(0);
  // The snapshots, the path and the tick are change signals: the state itself is read through the adapter.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const current = useMemo(() => (hydrated ? peekStaffAccess() : SIGNED_OUT), [hydrated, dbSnapshot, sessionSnapshot, pathname, tick]);
  const { expiresAt } = current;

  useEffect(() => {
    if (expiresAt === undefined) return;
    const recheck = () => setTick((t) => t + 1);
    const timer = setTimeout(recheck, Math.min(Math.max(expiresAt - now(), 0) + 50, 2 ** 31 - 1));
    window.addEventListener("focus", recheck);
    document.addEventListener("visibilitychange", recheck);
    return () => {
      clearTimeout(timer);
      window.removeEventListener("focus", recheck);
      document.removeEventListener("visibilitychange", recheck);
    };
  }, [expiresAt]);

  // Keep the same object while nothing changed, so effects keyed on it do not re-run on every re-check.
  const key = JSON.stringify(current);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const access = useMemo(() => current, [key]);
  return { status: hydrated ? "ready" : "loading", access };
}
