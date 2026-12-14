"use client";

import { INVENTORY_ADMIN } from "@/lib/labels/admin";
import { HoldsList } from "./HoldsList";
import { useReservations } from "./useInventory";

const T = INVENTORY_ADMIN.holds;

/** "Hàng đang giữ chỗ": every active hold of every SKU. Lapsed holds drop out by themselves when their countdown ends. */
export function HoldsTab() {
  const load = useReservations();
  const orders = load.status === "ready" ? new Set(load.data.map((h) => h.orderCode)).size : 0;
  const units = load.status === "ready" ? load.data.reduce((n, h) => n + h.quantity, 0) : 0;
  return (
    <div className="space-y-3">
      <p className="max-w-[70ch] text-sm text-ink-soft">{T.intro}</p>
      {load.status === "loading" && <div role="status" aria-label={INVENTORY_ADMIN.loading} className="h-24 animate-pulse rounded-tile bg-line" />}
      {(load.status === "error" || load.status === "forbidden" || load.status === "missing") && (
        <div role="alert" className="flex flex-wrap items-center gap-3 rounded-tile bg-sale-soft px-4 py-3 text-sm font-medium text-sale-deep">
          <span>{T.loadError}</span>
          <button type="button" onClick={load.reload} className="rounded-tile border border-sale px-3 py-1 font-semibold hover:bg-shell">
            {INVENTORY_ADMIN.retry}
          </button>
        </div>
      )}
      {load.status === "ready" && load.data.length === 0 && (
        <div className="flex flex-col items-center rounded-slot border-2 border-dashed border-line bg-shell px-6 py-12 text-center">
          <span aria-hidden="true" className="hold-stripes mb-4 size-10 rounded-full" />
          <p className="font-display text-lg font-semibold">{T.empty.title}</p>
          <p className="mt-1.5 max-w-[48ch] text-sm text-ink-soft">{T.empty.message}</p>
        </div>
      )}
      {load.status === "ready" && load.data.length > 0 && (
        <>
          <p role="status" className="text-sm text-ink-soft">
            {T.total(units, orders)}
          </p>
          <HoldsList holds={load.data} onElapsed={load.reload} label={T.title} />
        </>
      )}
    </div>
  );
}
