"use client";

import { useEffect, useRef } from "react";
import { useAdapterNow } from "@/features/order/useHoldCountdown";
import { formatCountdown } from "@/lib/format";
import { INVENTORY_ADMIN } from "@/lib/labels/admin";
import type { StockReservation } from "@/lib/models/admin";

const T = INVENTORY_ADMIN.holds;

/** Time left of a Mock Payment hold, ticking on the adapter's clock (so "Tua nhanh" moves it); calls `onElapsed` once at zero so the list re-reads and the hold drops out. */
export function HoldTimer({ expiresAt, onElapsed }: { expiresAt: string; onElapsed: () => void }) {
  const now = useAdapterNow();
  const left = now === null ? null : Math.max(0, Date.parse(expiresAt) - now);
  const fired = useRef(false);
  const callback = useRef(onElapsed);
  useEffect(() => {
    callback.current = onElapsed;
  });
  useEffect(() => {
    if (left === 0 && !fired.current) {
      fired.current = true;
      callback.current();
    }
  }, [left]);
  if (left === null) return null;
  return (
    <span className={`font-semibold tabular-nums ${left < 60_000 ? "text-sale-deep" : "text-amber-deep"}`} data-testid="hold-countdown">
      {T.remaining(formatCountdown(left))}
    </span>
  );
}

/** What the hold lasts until: a live countdown, or the words for holds kept until the order ships or is cancelled. */
export function HoldUntil({ hold, onElapsed }: { hold: StockReservation; onElapsed: () => void }) {
  if (hold.expiresAt) return <HoldTimer expiresAt={hold.expiresAt} onElapsed={onElapsed} />;
  return <span className="text-ink-soft">{hold.paid ? T.paid : T.untilShipped}</span>;
}
