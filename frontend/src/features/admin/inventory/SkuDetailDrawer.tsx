"use client";

import Link from "next/link";
import { Dialog } from "@/components/Dialog";
import { formatDateTime } from "@/lib/format";
import { INVENTORY_ADMIN, STOCK_REASON_LABEL } from "@/lib/labels/admin";
import type { AdminInventoryRow, StockMovement } from "@/lib/models/admin";
import { HoldsList, orderHref } from "./HoldsList";
import { SkuIdentity } from "./SkuIdentity";
import { useReservations, useStockMovements } from "./useInventory";

const T = INVENTORY_ADMIN.drawer;

function Movement({ m }: { m: StockMovement }) {
  const up = m.delta > 0;
  return (
    <li data-movement={m.reason} className="border-t border-line py-3 first:border-t-0">
      <div className="flex flex-wrap items-baseline justify-between gap-x-3">
        <p className="font-semibold">{STOCK_REASON_LABEL[m.reason]}</p>
        <time dateTime={m.at} className="text-xs text-ink-soft">
          {formatDateTime(m.at)}
        </time>
      </div>
      <p className="mt-0.5 flex items-baseline gap-2 text-sm">
        <span className={`font-display text-lg font-bold tabular-nums ${up ? "text-green-deep" : m.delta < 0 ? "text-sale-deep" : ""}`}>
          {up ? "+" : ""}
          {m.delta}
        </span>
        <span className="tabular-nums text-ink-soft">
          <span className="sr-only">Tồn thực tế </span>
          {T.change(m.before, m.after)}
        </span>
      </p>
      {m.note && <p className="mt-1 text-sm">{m.note}</p>}
      <p className="mt-1 text-xs text-ink-soft">
        {T.by(m.by)}
        {m.orderCode && (
          <>
            {" · "}
            <Link href={orderHref(m.orderCode)} aria-label={T.orderLink(m.orderCode)} className="font-semibold text-lagoon hover:underline">
              {T.order(m.orderCode)}
            </Link>
          </>
        )}
      </p>
    </li>
  );
}

/** One SKU in full: its figures, the active holds that make up "Đang giữ chỗ", and its movement history (read-only, newest first). */
export function SkuDetailDrawer({ row, onClose }: { row: AdminInventoryRow; onClose: () => void }) {
  const holds = useReservations(row.sku);
  const history = useStockMovements(row.sku);
  const retry = (reload: () => void) => (
    <div role="alert" className="flex flex-wrap items-center gap-3 rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep">
      <span>{T.loadError}</span>
      <button type="button" onClick={reload} className="rounded-tile border border-sale px-3 py-1 font-semibold hover:bg-shell">
        {INVENTORY_ADMIN.retry}
      </button>
    </div>
  );
  return (
    <Dialog open onClose={onClose} title={T.title()} placement="drawer">
      <div className="space-y-5">
        <SkuIdentity row={row} />
        <dl aria-label={T.figures} className="grid grid-cols-3 gap-2 text-center">
          {[
            [INVENTORY_ADMIN.dialog.onHand, row.onHand],
            [INVENTORY_ADMIN.dialog.reserved, row.reserved],
            [INVENTORY_ADMIN.dialog.available, row.available],
          ].map(([label, value]) => (
            <div key={label} className="rounded-tile bg-mist px-2 py-2">
              <dt className="text-xs text-ink-soft">{label}</dt>
              <dd className="font-display text-xl font-bold tabular-nums">{value}</dd>
            </div>
          ))}
        </dl>

        <section aria-labelledby="drawer-holds">
          <h3 id="drawer-holds" className="font-display text-base font-bold">
            {T.holdsTitle}
          </h3>
          {holds.status === "loading" && <div role="status" aria-label={INVENTORY_ADMIN.loading} className="mt-2 h-12 animate-pulse rounded-tile bg-line" />}
          {(holds.status === "error" || holds.status === "forbidden" || holds.status === "missing") && <div className="mt-2">{retry(holds.reload)}</div>}
          {holds.status === "ready" && holds.data.length === 0 && <p className="mt-1 text-sm text-ink-soft">{T.holdsEmpty}</p>}
          {holds.status === "ready" && holds.data.length > 0 && (
            <div className="mt-2 space-y-2">
              <p role="status" className="text-sm text-ink-soft">
                {T.holdsSum(holds.data.reduce((n, h) => n + h.quantity, 0), new Set(holds.data.map((h) => h.orderCode)).size)}
              </p>
              <HoldsList holds={holds.data} onElapsed={holds.reload} label={`${T.holdsTitle} ${row.sku}`} compact />
            </div>
          )}
        </section>

        <section aria-labelledby="drawer-history">
          <h3 id="drawer-history" className="font-display text-base font-bold">
            {T.historyTitle}
          </h3>
          <p className="text-xs text-ink-soft">{T.historyNote}</p>
          {history.status === "loading" && <div role="status" aria-label={INVENTORY_ADMIN.loading} className="mt-2 h-12 animate-pulse rounded-tile bg-line" />}
          {(history.status === "error" || history.status === "forbidden" || history.status === "missing") && <div className="mt-2">{retry(history.reload)}</div>}
          {history.status === "ready" && history.data.length === 0 && <p className="mt-2 text-sm text-ink-soft">{T.historyEmpty}</p>}
          {history.status === "ready" && history.data.length > 0 && (
            <ul aria-label={T.historyTitle} className="mt-1">
              {history.data.map((m) => (
                <Movement key={m.id} m={m} />
              ))}
            </ul>
          )}
        </section>
      </div>
    </Dialog>
  );
}
