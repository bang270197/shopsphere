"use client";

import Link from "next/link";
import { formatDateTime } from "@/lib/format";
import { INVENTORY_ADMIN } from "@/lib/labels/admin";
import type { StockReservation } from "@/lib/models/admin";
import { HoldUntil } from "./HoldTimer";

const T = INVENTORY_ADMIN.holds;
const BASE = "grid grid-cols-[minmax(0,1fr)_auto] gap-x-3 gap-y-1";
/** Seven columns when there is room (the holds tab); the drawer keeps the stacked layout. */
const WIDE = "xl:grid-cols-[9.5rem_minmax(0,1fr)_4.5rem_10rem_11rem_8rem_8rem] xl:items-center";

export const orderHref = (code: string) => `/admin/don-hang/${code}`;
const optionText = (options: Record<string, string>) => Object.values(options).join(" · ");

/** The active holds: order (a link to the admin order), product, quantity, type, what it lasts until, since when, customer. */
export function HoldsList({ holds, onElapsed, label, compact = false }: { holds: StockReservation[]; onElapsed: () => void; label: string; compact?: boolean }) {
  const cell = "text-xs font-semibold text-ink-soft";
  const grid = compact ? BASE : `${BASE} ${WIDE}`;
  const span = compact ? "col-span-2" : "col-span-2 xl:col-span-1";
  const col = compact ? "" : "xl:col-start-auto xl:row-start-auto";
  return (
    <div className="overflow-hidden rounded-slot ring-1 ring-line">
      {!compact && (
        <div aria-hidden="true" className={`hidden border-b border-line bg-mist/60 px-4 py-2 xl:grid ${grid}`}>
          <span className={cell}>{T.columns.order}</span>
          <span className={cell}>{T.columns.product}</span>
          <span className={`${cell} text-right`}>{T.columns.quantity}</span>
          <span className={cell}>{T.columns.type}</span>
          <span className={cell}>{T.columns.until}</span>
          <span className={cell}>{T.columns.since}</span>
          <span className={cell}>{T.columns.customer}</span>
        </div>
      )}
      <ul aria-label={label}>
        {holds.map((h) => (
          <li key={`${h.orderCode}:${h.sku}`} data-order-code={h.orderCode} className={`${grid} border-t border-line bg-shell px-3 py-3 text-sm first:border-t-0 md:px-4`}>
            <p className="font-semibold">
              <Link href={orderHref(h.orderCode)} aria-label={T.openOrder(h.orderCode)} className="text-lagoon hover:underline">
                {h.orderCode}
              </Link>
            </p>
            <div className={`col-start-1 min-w-0 ${col}`}>
              <p className="truncate font-medium" title={h.productName}>
                {h.productName}
              </p>
              <p className="truncate text-xs text-ink-soft">{[h.sku, optionText(h.options)].filter(Boolean).join(" · ")}</p>
            </div>
            <p className={`col-start-2 row-start-1 text-right font-display font-bold tabular-nums ${col}`}>
              <span className="sr-only">Số lượng </span>
              {h.quantity}
            </p>
            <p className={span}>{h.paymentMethod === "COD" ? T.typeCod : T.typeMock}</p>
            <p className={span}>
              <HoldUntil hold={h} onElapsed={onElapsed} />
            </p>
            <p className={`${span} text-ink-soft`}>{formatDateTime(h.since)}</p>
            <p className={`${span} min-w-0 truncate`} title={h.customerName}>
              {h.customerName}
            </p>
          </li>
        ))}
      </ul>
    </div>
  );
}
