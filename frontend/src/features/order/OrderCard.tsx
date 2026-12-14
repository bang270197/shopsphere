import Link from "next/link";
import { useId } from "react";
import { formatDateTime, formatVnd } from "@/lib/format";
import { ORDER_ACTION_LABEL, ORDER_STATUS_HEADING, PAYMENT_METHOD_LIST_LABEL, PAYMENT_STATUS_HEADING } from "@/lib/labels/vi";
import type { Order } from "@/lib/models/order";
import { canTrackOrder } from "@/lib/orderRules";
import { orderDetailHref, trackingHref } from "./orderListUrl";
import { SnapshotArt } from "./SnapshotArt";
import { OrderStatusBadge, PaymentStatusBadge } from "./StatusBadges";

export const VIEW_DETAILS_LABEL = "Xem chi tiết";

/** The first line stands for the order; everything shown comes from the stored price snapshot, never the live catalog. */
function Representative({ order }: { order: Order }) {
  const [first, ...rest] = order.lines;
  const units = order.lines.reduce((sum, l) => sum + l.quantity, 0);
  const stacked = rest.length > 0;
  return (
    <div className="flex min-w-0 items-start gap-4">
      <div className="relative size-20 shrink-0">
        {stacked && <span aria-hidden="true" className="absolute inset-0 translate-x-1.5 translate-y-1.5 rounded-tile bg-mist ring-1 ring-line" />}
        {rest.length > 1 && <span aria-hidden="true" className="absolute inset-0 translate-x-0.5 translate-y-0.5 rounded-tile bg-shell ring-1 ring-line" />}
        <div className="relative size-full overflow-hidden rounded-tile ring-1 ring-line">
          <SnapshotArt thumbnail={first.thumbnail} sizes="80px" />
        </div>
      </div>
      <div className="min-w-0 flex-1">
        <p className="line-clamp-2 font-medium leading-snug">
          {first.name} <span className="whitespace-nowrap font-semibold text-ink-soft">× {first.quantity}</span>
        </p>
        {stacked && <p className="mt-1 text-sm text-ink-soft">và {rest.length} sản phẩm khác</p>}
        <p className="mt-1 text-sm text-ink-soft">Tổng {units} sản phẩm</p>
      </div>
    </div>
  );
}

const button = "grid min-h-11 flex-1 place-items-center whitespace-nowrap rounded-tile px-2 text-center sm:px-4 text-sm font-semibold sm:flex-none";

/**
 * One order in the list: the order code is the heading, a perforated line separates the docket (code, placed time)
 * from its contents, and the order status and payment status are two separate labelled badges (they never merge).
 */
export function OrderCard({ order, listSearch }: { order: Order; /** The list's query string, so the detail page can take the customer back to the same filters. */ listSearch?: string }) {
  const headingId = useId();
  return (
    <article aria-labelledby={headingId} className="rounded-slot bg-shell ring-1 ring-line">
      <header className="flex flex-wrap items-baseline justify-between gap-x-6 gap-y-1 px-4 pb-3 pt-4 md:px-5">
        <h3 id={headingId} className="font-mono text-base font-semibold tracking-wide">
          {order.code}
        </h3>
        <p className="text-sm text-ink-soft">
          Đặt lúc <time dateTime={order.placedAt}>{formatDateTime(order.placedAt)}</time>
        </p>
      </header>
      <div aria-hidden="true" className="relative border-t-2 border-dashed border-line">
        <span className="absolute -left-2.5 -top-2.5 size-5 rounded-full bg-mist" />
        <span className="absolute -right-2.5 -top-2.5 size-5 rounded-full bg-mist" />
      </div>
      <div className="grid gap-4 p-4 md:p-5 lg:grid-cols-[minmax(0,1.3fr)_minmax(0,1fr)_auto] lg:gap-6">
        <Representative order={order} />
        <dl className="grid content-start gap-3 text-sm">
          <div>
            <dt className="mb-1 text-ink-soft">{ORDER_STATUS_HEADING}</dt>
            <dd>
              <OrderStatusBadge status={order.status} />
            </dd>
          </div>
          <div>
            <dt className="mb-1 text-ink-soft">{PAYMENT_STATUS_HEADING}</dt>
            <dd>
              <PaymentStatusBadge order={order} />
              <p className="mt-1.5 text-ink-soft">{PAYMENT_METHOD_LIST_LABEL[order.payment.method]}</p>
            </dd>
          </div>
        </dl>
        <div className="flex flex-col gap-3 border-t border-line pt-4 lg:min-w-52 lg:items-end lg:border-t-0 lg:pt-0">
          <p className="flex items-baseline justify-between gap-3 lg:flex-col lg:items-end lg:gap-0.5">
            <span className="text-sm text-ink-soft">Tổng tiền</span>
            <span data-testid="order-card-total" className="font-display text-xl font-bold">
              {formatVnd(order.total)}
            </span>
          </p>
          <div className="flex gap-2 lg:justify-end">
            <Link href={orderDetailHref(order.code, listSearch)} className={`${button} bg-lagoon text-shell hover:bg-lagoon-deep`}>
              {VIEW_DETAILS_LABEL}
            </Link>
            {canTrackOrder(order) && (
              <Link href={trackingHref(order.code, listSearch)} className={`${button} border-2 border-lagoon bg-shell text-lagoon hover:bg-lagoon-soft`}>
                {ORDER_ACTION_LABEL.track}
              </Link>
            )}
          </div>
        </div>
      </div>
    </article>
  );
}
