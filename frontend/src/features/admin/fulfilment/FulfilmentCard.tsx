import Link from "next/link";
import { OrderStatusBadge, PaymentStatusBadge } from "@/features/order/StatusBadges";
import { formatDateTime, formatVnd } from "@/lib/format";
import { FULFILMENT_ADMIN } from "@/lib/labels/fulfilment";
import { ORDER_ADMIN } from "@/lib/labels/admin";
import type { FulfilmentItem, FulfilmentTab } from "@/lib/models/admin";
import type { Staff } from "@/lib/models/staff";
import { can } from "@/lib/permissions";
import { ORDER_RAIL } from "../shared/statusStyles";
import { adminOrderHref } from "../orders/adminOrderUrl";
import { itemsSummary, unitCount } from "../orders/adminOrderViewModel";
import { fulfilmentActions, type FulfilmentAction, type FulfilmentActionId } from "./fulfilmentActions";
import { shippingSummary, urgencyOf, waitingText, type Urgency } from "./fulfilmentViewModel";

const T = FULFILMENT_ADMIN;

const WAIT_TONE: Record<Urgency, string> = {
  normal: "bg-mist text-ink",
  late: "bg-amber-soft text-amber-deep",
  overdue: "bg-sale-soft text-sale-deep",
};

const EMPHASIS: Record<FulfilmentAction["emphasis"], string> = {
  primary: "bg-lagoon text-shell hover:bg-lagoon-deep",
  quiet: "border-2 border-line bg-shell text-ink hover:bg-mist",
};

interface Props {
  item: FulfilmentItem;
  tab: FulfilmentTab;
  nowMs: number;
  staff: Staff | null;
  /** The code of the order whose action is running, so its buttons read busy and every other card stays usable. */
  busyCode: string | null;
  onAction: (id: FulfilmentActionId, item: FulfilmentItem) => void;
}

/** One order on the board: how long it has waited, who and where, what, how it is paid (method and status apart), and the one action it needs. */
export function FulfilmentCard({ item, tab, nowMs, staff, busyCode, onAction }: Props) {
  const { order, customer } = item;
  const actions = fulfilmentActions(order, staff);
  const shipping = shippingSummary(order);
  const urgency = urgencyOf(tab, item.since, nowMs);
  const canOpen = can(staff, "orders.view");
  const busy = busyCode === order.code;
  const codPending = order.payment.method === "COD" && order.payment.status === "PENDING";

  return (
    <li data-order={order.code} data-urgency={urgency} className={`grid gap-x-5 gap-y-3 border-l-4 ${ORDER_RAIL[order.status]} border-t border-t-line bg-shell p-3 first:border-t-0 md:p-4 xl:grid-cols-[9.75rem_minmax(0,1fr)_13rem]`}>
      <div className={`flex flex-row items-baseline gap-x-3 rounded-tile px-3 py-2 xl:flex-col xl:gap-x-0 ${WAIT_TONE[urgency]}`}>
        <p className="text-xs font-semibold">{T.waitLabel[tab]}</p>
        <p data-testid="waiting" className="font-display text-lg font-bold leading-tight">
          {tab === "recent" ? formatDateTime(item.since) : waitingText(item.since, nowMs)}
        </p>
      </div>

      <div className="grid min-w-0 gap-x-6 gap-y-2 md:grid-cols-2">
        <div className="min-w-0">
          {canOpen ? (
            <Link href={adminOrderHref(order.code)} aria-label={T.card.viewOrder(order.code)} className="inline-flex min-h-8 items-center font-mono text-sm font-semibold tracking-wide text-lagoon-deep hover:underline">
              {order.code}
            </Link>
          ) : (
            <span className="inline-flex min-h-8 items-center font-mono text-sm font-semibold tracking-wide">{order.code}</span>
          )}
          <p className="truncate text-sm font-semibold" data-cell="customer">
            {customer.name} <span className="text-xs font-normal tabular-nums text-ink-soft">{customer.phone}</span>
          </p>
          <p className="text-xs text-ink-soft" data-cell="city">
            {T.card.city}: <span className="font-medium text-ink">{order.shippingAddress.province}</span>
          </p>
        </div>
        <div className="min-w-0">
          <p className="line-clamp-2 text-sm" data-cell="items">
            {itemsSummary(order)}
          </p>
          <p className="text-xs text-ink-soft">
            {T.card.units(unitCount(order))} · <span className="font-semibold tabular-nums text-ink">{formatVnd(order.total)}</span>
          </p>
          <div className="mt-1.5 flex flex-wrap items-center gap-x-3 gap-y-1">
            <span className="sr-only">{T.card.orderStatus}: </span>
            <OrderStatusBadge status={order.status} size="sm" />
            <span className="sr-only">{T.card.paymentStatus}: </span>
            <PaymentStatusBadge order={order} size="sm" />
            <span className="text-xs font-medium text-ink-soft" data-cell="method">
              {ORDER_ADMIN.methodShort[order.payment.method]}
            </span>
          </div>
          {codPending && tab !== "prepare" && tab !== "processing" && <p className="mt-1 text-xs font-medium text-amber-deep">{order.status === "COMPLETED" ? T.card.codMissing : T.card.codDue(formatVnd(order.payment.amount))}</p>}
        </div>
        {(tab === "shipping" || tab === "recent") && (
          <div className="md:col-span-2" data-testid="shipping-summary">
            {shipping.length > 0 ? (
              <dl className="flex flex-wrap gap-x-5 gap-y-1 rounded-tile bg-mist px-3 py-2 text-xs">
                {shipping.map((row) => (
                  <div key={row.label} className="flex min-w-0 gap-1.5">
                    <dt className="text-ink-soft">{row.label}:</dt>
                    <dd className={`min-w-0 break-words font-semibold ${row.label === T.card.tracking ? "font-mono tracking-wide" : ""}`}>{row.value}</dd>
                  </div>
                ))}
              </dl>
            ) : (
              <p className="rounded-tile bg-mist px-3 py-2 text-xs text-ink-soft">{T.card.noShipping}</p>
            )}
          </div>
        )}
      </div>

      <div className="flex flex-wrap items-start gap-2 xl:flex-col xl:items-stretch">
        {actions.map((action) => (
          <button
            key={action.id}
            type="button"
            disabled={busy}
            onClick={() => onAction(action.id, item)}
            className={`inline-flex min-h-10 items-center justify-center whitespace-nowrap rounded-tile px-4 text-sm font-semibold disabled:opacity-60 ${EMPHASIS[action.emphasis]}`}
          >
            {busy && action.emphasis === "primary" ? T.actions.busy : action.label}
          </button>
        ))}
      </div>
    </li>
  );
}
