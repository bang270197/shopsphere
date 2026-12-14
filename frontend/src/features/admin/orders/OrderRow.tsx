import Link from "next/link";
import { formatDateTime, formatVnd } from "@/lib/format";
import { ORDER_ADMIN } from "@/lib/labels/admin";
import type { AdminOrder } from "@/lib/models/admin";
import { OrderStatusBadge, PaymentStatusBadge } from "@/features/order/StatusBadges";
import { ORDER_RAIL } from "../shared/statusStyles";
import { adminOrderHref } from "./adminOrderUrl";
import { itemsSummary } from "./adminOrderViewModel";

const T = ORDER_ADMIN;

/** Columns on wide screens: order, customer, items, total, the two statuses, view. Below that each row stacks into three short lines. */
export const ORDER_ROW_GRID = "grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-2 xl:grid-cols-[9rem_8.5rem_minmax(0,1fr)_5.5rem_10.5rem_11rem_3.5rem] xl:gap-x-3";

export function OrderRow({ row, listSearch }: { row: AdminOrder; listSearch?: string }) {
  const { order, customer } = row;
  return (
    <li data-order={order.code} className={`${ORDER_ROW_GRID} border-l-4 ${ORDER_RAIL[order.status]} border-t border-t-line bg-shell px-3 py-3 first:border-t-0 md:px-4`}>
      <div className="min-w-0">
        <Link href={adminOrderHref(order.code, listSearch)} className="inline-flex min-h-8 items-center font-mono text-sm font-semibold tracking-wide text-lagoon-deep hover:underline">
          {order.code}
        </Link>
        <p className="text-xs text-ink-soft">
          <time dateTime={order.placedAt}>{formatDateTime(order.placedAt)}</time>
        </p>
      </div>
      <div className="col-start-2 row-start-1 text-right xl:col-start-4 xl:row-start-1">
        <p className="font-display text-base font-bold tabular-nums" data-cell="total">
          {formatVnd(order.total)}
        </p>
      </div>
      <div className="col-span-2 flex min-w-0 flex-wrap items-baseline gap-x-3 xl:col-span-1 xl:col-start-2 xl:row-start-1 xl:block">
        <p className="truncate text-sm font-semibold" data-cell="customer">
          {customer.name}
        </p>
        <p className="text-xs tabular-nums text-ink-soft">{customer.phone}</p>
      </div>
      <p className="col-span-2 line-clamp-2 min-w-0 text-sm text-ink-soft xl:col-span-1 xl:col-start-3 xl:row-start-1" data-cell="items">
        {itemsSummary(order)}
      </p>
      <div className="col-span-2 flex flex-wrap items-center gap-x-4 gap-y-1.5 xl:contents">
        <div className="xl:col-start-5 xl:row-start-1">
          <span className="sr-only">{T.columns.status}: </span>
          <OrderStatusBadge status={order.status} size="sm" />
        </div>
        <div className="flex flex-col items-start gap-0.5 xl:col-start-6 xl:row-start-1">
          <span className="sr-only">{T.columns.payment}: </span>
          <PaymentStatusBadge order={order} size="sm" />
          <span className="text-xs text-ink-soft">{T.methodShort[order.payment.method]}</span>
        </div>
      </div>
      <Link
        href={adminOrderHref(order.code, listSearch)}
        aria-label={T.viewLabel(order.code)}
        className="hidden min-h-9 items-center justify-center whitespace-nowrap rounded-tile border border-line px-3 text-sm font-semibold hover:bg-mist xl:col-start-7 xl:row-start-1 xl:inline-flex"
      >
        {T.view}
      </Link>
    </li>
  );
}
