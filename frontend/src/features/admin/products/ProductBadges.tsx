import { PRODUCT_ADMIN } from "@/lib/labels/admin";
import type { AdminProductRow } from "@/lib/models/admin";
import type { StockStatus } from "@/lib/stock";
import { STOCK_STYLE } from "../shared/statusStyles";

const T = PRODUCT_ADMIN;

/** Reservation-aware stock: the status word (never a code), the units that can be sold, and the units held. */
export function StockCell({ status, available, reserved }: { status: StockStatus; available: number; reserved: number }) {
  const style = STOCK_STYLE[status];
  return (
    <div className="min-w-0 text-sm">
      <p className={`flex items-center gap-1.5 font-semibold ${style.text}`}>
        <span aria-hidden="true" className={`size-2 shrink-0 rounded-full ${style.dot}`} />
        {T.stockOptions[status]}
      </p>
      <p className="text-xs tabular-nums text-ink-soft">
        {T.available(available)}
        {reserved > 0 && <span> · {T.reserved(reserved)}</span>}
      </p>
    </div>
  );
}

export function VisibilityBadge({ row }: { row: Pick<AdminProductRow, "hidden" | "listed" | "hiddenByCategory"> }) {
  if (row.listed) {
    return (
      <span className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-full bg-green-soft px-2.5 py-1 text-xs font-semibold text-green-deep">
        <span aria-hidden="true" className="size-2 rounded-full bg-current" />
        {T.listed}
      </span>
    );
  }
  return (
    <span title={row.hidden ? T.hiddenTip : T.hiddenByCategoryTip} className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-full bg-slate-soft px-2.5 py-1 text-xs font-semibold text-slate-deep">
      <span aria-hidden="true" className="size-2 rounded-full border-2 border-current" />
      {row.hidden ? T.hidden : T.hiddenByCategory}
    </span>
  );
}
