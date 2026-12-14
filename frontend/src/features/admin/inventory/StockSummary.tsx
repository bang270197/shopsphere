import { INVENTORY_ADMIN } from "@/lib/labels/admin";
import type { AdminStockFilter, InventorySummary } from "@/lib/models/admin";

const T = INVENTORY_ADMIN.summary;

const PARTS: { status: AdminStockFilter; fill: string; dot: string; text: string }[] = [
  { status: "OUT_OF_STOCK", fill: "bg-sale", dot: "bg-sale", text: "text-sale-deep" },
  { status: "LOW_STOCK", fill: "bg-marigold", dot: "bg-marigold", text: "text-amber-deep" },
  { status: "IN_STOCK", fill: "bg-green-deep", dot: "bg-green-deep", text: "text-green-deep" },
];

/**
 * The warning strip: every active SKU as one proportional bar (out, low, fine), each group a one-click filter. The low
 * and out figures are the dashboard's.
 */
export function StockSummary({ summary, active, onPick }: { summary: InventorySummary; active?: AdminStockFilter; onPick: (status: AdminStockFilter | undefined) => void }) {
  const count: Record<AdminStockFilter, number> = { OUT_OF_STOCK: summary.out, LOW_STOCK: summary.low, IN_STOCK: summary.ok };
  const label: Record<AdminStockFilter, string> = { OUT_OF_STOCK: T.out(summary.out), LOW_STOCK: T.low(summary.low), IN_STOCK: T.ok(summary.ok) };
  const note: Record<AdminStockFilter, string> = { OUT_OF_STOCK: T.outNote, LOW_STOCK: T.lowNote, IN_STOCK: T.okNote };
  return (
    <section aria-label={T.group} className="rounded-slot bg-shell p-4 ring-1 ring-line md:p-5" data-testid="stock-summary">
      <div role="img" aria-label={T.chart(summary.ok, summary.low, summary.out)} className="flex h-3 w-full gap-0.5 overflow-hidden rounded-full bg-line">
        {PARTS.map((p) => (count[p.status] > 0 ? <span key={p.status} className={p.fill} style={{ flexGrow: count[p.status], flexBasis: 0 }} /> : null))}
      </div>
      <ul className="mt-3 grid gap-2 sm:grid-cols-3">
        {PARTS.map((p) => {
          const on = active === p.status;
          return (
            <li key={p.status}>
              <button
                type="button"
                aria-pressed={on}
                onClick={() => onPick(on ? undefined : p.status)}
                className={`flex w-full items-center gap-3 rounded-tile border px-3 py-2 text-left hover:bg-mist ${on ? "border-lagoon bg-lagoon-soft" : "border-line"}`}
              >
                <span aria-hidden="true" className={`size-2.5 shrink-0 rounded-full ${p.dot}`} />
                <span className="min-w-0 flex-1">
                  <span className={`block text-sm font-semibold ${p.text}`}>{label[p.status]}</span>
                  <span className="block text-xs text-ink-soft">{note[p.status]}</span>
                </span>
              </button>
            </li>
          );
        })}
      </ul>
      <p className="mt-3 text-xs text-ink-soft">
        {T.total(summary.skus, summary.onHandUnits, summary.reservedUnits)}. {T.hint}
      </p>
    </section>
  );
}
