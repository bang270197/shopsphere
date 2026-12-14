import Link from "next/link";
import { ORDER_ADMIN } from "@/lib/labels/admin";
import { ORDER_STATUS_LABEL } from "@/lib/labels/vi";
import type { OrderStatus, OrderTabCounts } from "@/lib/models/order";
import { STATUS_FILTER_OPTIONS } from "@/features/order/orderListUrl";
import { ORDER_DOT } from "../shared/statusStyles";
import { buildAdminOrderHref, type AdminOrderListState } from "./adminOrderUrl";

const T = ORDER_ADMIN;

function Chip({ href, on, dot, label, count }: { href: string; on: boolean; dot?: string; label: string; count: number | undefined }) {
  return (
    <li className="shrink-0">
      <Link
        href={href}
        replace
        scroll={false}
        aria-current={on ? "true" : undefined}
        className={`flex min-h-10 items-center gap-2 whitespace-nowrap rounded-tile border px-3 text-sm font-semibold ${on ? "border-lagoon bg-lagoon-soft text-lagoon-deep" : "border-line bg-shell text-ink-soft hover:border-lagoon hover:text-ink"}`}
      >
        {dot && <span aria-hidden="true" className={`size-2 shrink-0 rounded-full ${dot}`} />}
        {label}
        {count !== undefined && <span className={`tabular-nums ${on ? "text-lagoon-deep" : count === 0 ? "text-ink-soft/60" : "text-ink"}`}>{count}</span>}
      </Link>
    </li>
  );
}

/** The order lifecycle as a row of filters with live counts: every order status (never merged with the payment status), in the order an order passes through them. */
export function OrderStatusChips({ state, counts }: { state: AdminOrderListState; counts: OrderTabCounts | undefined }) {
  return (
    <nav aria-label={T.statusGroup}>
      <ul className="no-scrollbar flex flex-wrap gap-2">
        <Chip href={buildAdminOrderHref(state, { status: undefined })} on={state.status === undefined} label={T.all} count={counts?.all} />
        {STATUS_FILTER_OPTIONS.map((status: OrderStatus) => (
          <Chip key={status} href={buildAdminOrderHref(state, { status })} on={state.status === status} dot={ORDER_DOT[status]} label={ORDER_STATUS_LABEL[status]} count={counts?.byStatus[status]} />
        ))}
      </ul>
    </nav>
  );
}
