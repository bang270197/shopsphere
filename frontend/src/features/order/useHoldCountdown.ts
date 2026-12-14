"use client";

import { useEffect, useRef, useSyncExternalStore } from "react";
import { subscribeDb } from "@/lib/api/mockDb";
import { currentTime } from "@/lib/api/transaction";

function subscribe(onTick: () => void): () => void {
  const timer = window.setInterval(onTick, 1000);
  const unsubscribe = subscribeDb(onTick);
  return () => {
    window.clearInterval(timer);
    unsubscribe();
  };
}

const getSecond = () => Math.floor(currentTime() / 1000);

/** The adapter's current time in ms, ticking once a second (and at once when the simulation fast-forwards). `null` until hydrated. */
export function useAdapterNow(): number | null {
  const second = useSyncExternalStore(subscribe, getSecond, () => null);
  return second === null ? null : second * 1000;
}

export interface HoldClock {
  /** Adapter time in ms; `null` before hydration. */
  nowMs: number | null;
  /** Time left in the hold, never negative; `null` before hydration or when there is no hold. */
  remainingMs: number | null;
}

/**
 * The hold countdown shared by the pending-payment states, the gateway and (later) tracking. It follows
 * the adapter's clock, so "Tua nhanh 15 phút" moves it, and calls `onElapsed` once when the hold reaches
 * zero so the page can re-read the order and flip to the expired state by itself.
 */
export function useHoldCountdown(expiresAt: string | undefined, onElapsed: () => void): HoldClock {
  const nowMs = useAdapterNow();
  const callback = useRef(onElapsed);
  const firedFor = useRef<string | undefined>(undefined);

  useEffect(() => {
    callback.current = onElapsed;
  }, [onElapsed]);

  const remainingMs = expiresAt === undefined || nowMs === null ? null : Math.max(0, Date.parse(expiresAt) - nowMs);

  useEffect(() => {
    if (expiresAt === undefined) {
      firedFor.current = undefined;
      return;
    }
    if (remainingMs === 0 && firedFor.current !== expiresAt) {
      firedFor.current = expiresAt;
      callback.current();
    }
  }, [expiresAt, remainingMs]);

  return { nowMs, remainingMs };
}
