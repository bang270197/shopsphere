"use client";

import { useId, useState } from "react";
import { DASHBOARD } from "@/lib/labels/admin";
import { ORDER_STATUS_LABEL } from "@/lib/labels/vi";
import type { DayCount, StatusCount } from "@/lib/models/admin";
import type { OrderStatus } from "@/lib/models/order";

/** Bar colour per status, from the same families as the order badges (waiting, going well, ended, refused). */
const BAR: Record<OrderStatus, string> = {
  PENDING_INVENTORY: "bg-marigold",
  PENDING_PAYMENT: "bg-marigold",
  CONFIRMED: "bg-lagoon",
  PROCESSING: "bg-lagoon",
  SHIPPED: "bg-lagoon-deep",
  COMPLETED: "bg-green-deep",
  CANCELLED: "bg-slate-deep",
  EXPIRED: "bg-slate-deep",
  REJECTED_OUT_OF_STOCK: "bg-sale",
};

/** "2026-12-12" as "12/12". */
export const shortDay = (date: string) => `${date.slice(8, 10)}/${date.slice(5, 7)}`;

function TableToggle({ children }: { children: (id: string) => React.ReactNode }) {
  const [open, setOpen] = useState(false);
  const id = useId();
  return (
    <div className="mt-3 border-t border-line pt-2">
      <button type="button" aria-expanded={open} aria-controls={id} onClick={() => setOpen((o) => !o)} className="rounded-tile px-2 py-1 text-sm font-semibold text-lagoon hover:bg-lagoon-soft">
        {open ? DASHBOARD.hideTable : DASHBOARD.showTable}
      </button>
      <div id={id} hidden={!open}>
        {children(id)}
      </div>
    </div>
  );
}

export function StatusBars({ rows }: { rows: StatusCount[] }) {
  if (rows.length === 0) return <p className="py-6 text-sm text-ink-soft">{DASHBOARD.byStatusEmpty}</p>;
  const max = Math.max(...rows.map((r) => r.count));
  const summary = rows.map((r) => `${ORDER_STATUS_LABEL[r.status]}: ${r.count}`).join("; ");
  return (
    <>
      <ul role="img" aria-label={DASHBOARD.chartLabelStatus(summary)} className="space-y-2">
        {rows.map((row) => (
          <li key={row.status} className="grid grid-cols-[minmax(7rem,10rem)_minmax(0,1fr)_2.5rem] items-center gap-3 text-sm">
            <span className="truncate">{ORDER_STATUS_LABEL[row.status]}</span>
            <span className="h-2.5 overflow-hidden rounded-full bg-mist">
              <span className={`block h-full rounded-full ${BAR[row.status]}`} style={{ width: `${(row.count / max) * 100}%` }} />
            </span>
            <span className="text-right font-semibold tabular-nums">{row.count}</span>
          </li>
        ))}
      </ul>
      <TableToggle>
        {() => (
          <table className="mt-2 w-full text-sm">
            <thead>
              <tr className="border-b border-line text-left text-ink-soft">
                <th scope="col" className="py-1.5 font-semibold">
                  {DASHBOARD.tableStatus}
                </th>
                <th scope="col" className="py-1.5 text-right font-semibold">
                  {DASHBOARD.tableCount}
                </th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.status} className="border-b border-line last:border-0">
                  <th scope="row" className="py-1.5 text-left font-normal">
                    {ORDER_STATUS_LABEL[row.status]}
                  </th>
                  <td className="py-1.5 text-right tabular-nums">{row.count}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </TableToggle>
    </>
  );
}

export function DayColumns({ days }: { days: DayCount[] }) {
  const max = Math.max(1, ...days.map((d) => d.count));
  const total = days.reduce((s, d) => s + d.count, 0);
  const summary = days.map((d) => `${shortDay(d.date)}: ${d.count}`).join("; ");
  return (
    <>
      {total === 0 && <p className="pb-2 text-sm text-ink-soft">{DASHBOARD.perDayEmpty}</p>}
      <div role="img" aria-label={DASHBOARD.chartLabelDay(summary)} className="grid h-48 grid-cols-14 gap-1.5 border-b border-line">
        {days.map((day, i) => (
          <div key={day.date} className="flex min-w-0 flex-col justify-end">
            <span className="mb-1 text-center text-xs font-semibold tabular-nums text-ink-soft">{day.count > 0 ? day.count : ""}</span>
            <span
              className={`block w-full rounded-t ${day.count > 0 ? (i === days.length - 1 ? "bg-lagoon-deep" : "bg-lagoon") : "bg-line"}`}
              style={{ height: day.count > 0 ? `${Math.max((day.count / max) * 80, 4)}%` : "2px" }}
            />
          </div>
        ))}
      </div>
      <div aria-hidden="true" className="mt-1 grid grid-cols-14 gap-1.5 text-center text-[11px] tabular-nums text-ink-soft">
        {days.map((day, i) => (
          <span key={day.date} className={`min-w-0 ${i % 2 === days.length % 2 ? "max-sm:invisible" : ""}`}>
            {shortDay(day.date)}
          </span>
        ))}
      </div>
      <TableToggle>
        {() => (
          <table className="mt-2 w-full max-w-md text-sm">
            <thead>
              <tr className="border-b border-line text-left text-ink-soft">
                <th scope="col" className="py-1.5 font-semibold">
                  {DASHBOARD.tableDay}
                </th>
                <th scope="col" className="py-1.5 text-right font-semibold">
                  {DASHBOARD.tableCount}
                </th>
              </tr>
            </thead>
            <tbody>
              {days.map((day) => (
                <tr key={day.date} className="border-b border-line last:border-0">
                  <th scope="row" className="py-1.5 text-left font-normal tabular-nums">
                    {shortDay(day.date)}
                  </th>
                  <td className="py-1.5 text-right tabular-nums">{day.count}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </TableToggle>
    </>
  );
}
