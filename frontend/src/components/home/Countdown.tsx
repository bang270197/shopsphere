"use client";

import { useSyncExternalStore } from "react";
import { clockParts, secondsLeftInSlot } from "@/lib/flash-slot";

function subscribe(onTick: () => void) {
  const id = window.setInterval(onTick, 1000);
  return () => window.clearInterval(id);
}

const getNow = () => Math.floor(Date.now() / 1000);

/** Countdown to the end of the current flash-sale slot. Shows dashes until hydrated. */
export function Countdown() {
  const now = useSyncExternalStore(subscribe, getNow, () => null);
  const parts = now === null ? { h: "--", m: "--", s: "--" } : clockParts(secondsLeftInSlot(new Date(now * 1000)));

  return (
    <div className="flex items-center gap-1.5 text-sm" role="timer" aria-label="Thời gian còn lại của khung giờ flash sale">
      <span className="mr-1 hidden sm:inline">Kết thúc sau</span>
      {([parts.h, parts.m, parts.s] as const).map((value, i) => (
        <span key={i} className="flex items-center gap-1.5">
          <span className="grid min-w-8 place-items-center rounded-sm bg-ink px-1.5 py-1 font-display text-base font-bold leading-none tabular-nums text-shell">
            {value}
          </span>
          {i < 2 && <span aria-hidden="true" className="font-bold">:</span>}
        </span>
      ))}
    </div>
  );
}
