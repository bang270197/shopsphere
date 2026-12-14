"use client";

import { useEffect, useMemo, useState } from "react";
import { useHydrated } from "@/components/useHydrated";
import { useDbSnapshot } from "@/features/order/useMockDb";
import { peekAddresses, peekSession, peekUser } from "@/lib/api/identity";
import { now } from "@/lib/api/runtime";
import type { Address, User } from "@/lib/models/identity";

export interface UseSession {
  /** "loading" on the server and during hydration; the session lives in browser storage. */
  status: "loading" | "ready";
  user: User | null;
}

/**
 * The signed-in customer. Re-evaluated when the stored database changes, when the tab regains focus
 * and at the instant the session expires, so an expired session turns into "signed out" without a reload.
 */
export function useSession(): UseSession {
  const hydrated = useHydrated();
  const snapshot = useDbSnapshot();
  const [tick, setTick] = useState(0);
  // The snapshot and the tick are only change signals: the session is read through the adapter.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const current = useMemo(() => (hydrated ? { user: peekUser(), expiresAt: peekSession()?.expiresAt } : { user: null, expiresAt: undefined }), [hydrated, snapshot, tick]);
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

  // Keep the same object while the profile is unchanged, so effects keyed on `user` do not re-run on every re-check.
  const userKey = JSON.stringify(current.user);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const user = useMemo(() => current.user, [userKey]);
  return { status: hydrated ? "ready" : "loading", user };
}

/** The signed-in customer's address book (default first); empty while loading or signed out. */
export function useAddressBook(): Address[] {
  const hydrated = useHydrated();
  const snapshot = useDbSnapshot();
  // eslint-disable-next-line react-hooks/exhaustive-deps
  return useMemo(() => (hydrated ? peekAddresses() : []), [hydrated, snapshot]);
}
