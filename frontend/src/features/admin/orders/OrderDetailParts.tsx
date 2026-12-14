import { useId, type ReactNode } from "react";
import { PaymentDisplayBadge } from "@/features/order/StatusBadges";
import { paymentDisplay } from "@/features/order/paymentDisplay";
import { ReceiptTotals } from "@/features/order/ReceiptTotals";
import { formatDateTime, formatVnd } from "@/lib/format";
import { ORDER_ADMIN } from "@/lib/labels/admin";
import { PAYMENT_METHOD_LABEL } from "@/lib/labels/vi";
import type { AdminOrder } from "@/lib/models/admin";
import type { Order } from "@/lib/models/order";
import { attemptRows, collectionNote, historyEntries, refundedAmount, shippingRows, unitCount, type ActorKind } from "./adminOrderViewModel";

const T = ORDER_ADMIN.detail;
const card = "rounded-slot bg-shell p-4 ring-1 ring-line md:p-5";
const heading = "font-display text-base font-semibold";

export function Card({ title, children, className = "" }: { title: string; children: ReactNode; className?: string }) {
  const id = useId();
  return (
    <section aria-labelledby={id} className={`${card} ${className}`}>
      <h2 id={id} className={heading}>
        {title}
      </h2>
      {children}
    </section>
  );
}

function Rows({ rows }: { rows: { label: string; value: ReactNode; testId?: string }[] }) {
  return (
    <dl className="mt-3 grid grid-cols-[auto_minmax(0,1fr)] gap-x-5 gap-y-2 text-sm">
      {rows.map((row) => (
        <div key={row.label} className="contents">
          <dt className="text-ink-soft">{row.label}</dt>
          <dd data-testid={row.testId} className="min-w-0 break-words font-medium">
            {row.value}
          </dd>
        </div>
      ))}
    </dl>
  );
}

export function GeneralCard({ order }: { order: Order }) {
  return (
    <Card title={T.general}>
      <Rows
        rows={[
          { label: T.code, value: <span className="font-mono">{order.code}</span> },
          { label: T.placed, value: <time dateTime={order.placedAt}>{formatDateTime(order.placedAt)}</time> },
          { label: T.updated, value: <time dateTime={order.updatedAt}>{formatDateTime(order.updatedAt)}</time> },
          { label: T.reservation, value: ORDER_ADMIN.reservationLabel[order.reservation], testId: "reservation" },
        ]}
      />
    </Card>
  );
}

export function CustomerCard({ customer }: { customer: AdminOrder["customer"] }) {
  const rows = [
    { label: T.customerName, value: customer.name },
    { label: T.phone, value: <span className="tabular-nums">{customer.phone}</span> },
    ...(customer.email ? [{ label: T.email, value: customer.email }] : []),
  ];
  return (
    <Card title={T.customer}>
      <Rows rows={rows} />
    </Card>
  );
}

export function AddressCard({ order }: { order: Order }) {
  const a = order.shippingAddress;
  return (
    <Card title={T.address}>
      <Rows
        rows={[
          { label: T.recipient, value: a.recipient },
          { label: T.phone, value: <span className="tabular-nums">{a.phone}</span> },
          {
            label: T.addressLabel,
            value: (
              <>
                {a.fullAddress}
                {a.label && <span className="ml-2 inline-block rounded-full bg-mist px-2 py-0.5 align-middle text-xs font-semibold text-ink-soft">{a.label}</span>}
              </>
            ),
          },
        ]}
      />
    </Card>
  );
}

export function ShippingCard({ order }: { order: Order }) {
  const rows = shippingRows(order);
  return (
    <Card title={T.shipping}>
      {order.shipping?.method && <Rows rows={[{ label: T.shippingMethod, value: order.shipping.method }]} />}
      {rows.length > 0 ? <Rows rows={rows} /> : <p className="mt-2 text-sm text-ink-soft">{T.shippingNone}</p>}
    </Card>
  );
}

/** Payment tracking, read only: method, status, the money, attempts with their results, refunds. COD says it is waiting for the cash. */
export function PaymentCard({ order }: { order: Order }) {
  const note = collectionNote(order);
  const attempts = attemptRows(order);
  const refunded = refundedAmount(order);
  return (
    <Card title={T.payment}>
      <dl className="mt-3 grid grid-cols-[auto_minmax(0,1fr)] items-center gap-x-5 gap-y-2 text-sm">
        <dt className="text-ink-soft">{T.method}</dt>
        <dd className="font-medium" data-testid="payment-method">
          {PAYMENT_METHOD_LABEL[order.payment.method]}
        </dd>
        <dt className="text-ink-soft">{T.status}</dt>
        <dd>
          <PaymentDisplayBadge display={paymentDisplay(order)} size="sm" />
        </dd>
        {order.payment.paidAt && (
          <>
            <dt className="text-ink-soft">{T.paidAt}</dt>
            <dd className="font-medium">{formatDateTime(order.payment.paidAt)}</dd>
          </>
        )}
      </dl>
      {note && (
        <p data-testid="collection-note" className="mt-3 rounded-tile bg-amber-soft px-3 py-2 text-sm font-medium text-amber-deep">
          {note}
        </p>
      )}
      <div className="mt-3 border-t border-line pt-2">
        <ReceiptTotals totals={{ subtotal: order.subtotal, shippingFee: order.shippingFee, discount: order.discount, total: order.total }} itemCount={unitCount(order)} labels={{ subtotal: "Tổng tiền hàng", total: "Tổng giá trị đơn hàng" }} />
      </div>
      <div className="mt-4 grid gap-4 md:grid-cols-2">
        <div>
          <h3 className="text-sm font-semibold">{T.attempts}</h3>
          {attempts.length === 0 ? (
            <p className="mt-1.5 text-sm text-ink-soft">{T.attemptsNone}</p>
          ) : (
            <ul className="mt-1.5 divide-y divide-line text-sm" data-testid="attempts">
              {attempts.map((a, i) => (
                <li key={`${a.at}-${i}`} className="flex items-baseline justify-between gap-3 py-1.5">
                  <span className={a.result === "SUCCEEDED" ? "font-medium text-green-deep" : a.result === "FAILED" ? "font-medium text-sale-deep" : "font-medium text-amber-deep"}>{a.label}</span>
                  <time dateTime={a.at} className="shrink-0 text-xs tabular-nums text-ink-soft">
                    {formatDateTime(a.at)}
                  </time>
                </li>
              ))}
            </ul>
          )}
        </div>
        <div>
          <h3 className="text-sm font-semibold">{T.refunds}</h3>
          {order.refunds.length === 0 ? (
            <p className="mt-1.5 text-sm text-ink-soft">{T.refundsNone}</p>
          ) : (
            <>
              <ul className="mt-1.5 divide-y divide-line text-sm" data-testid="refunds">
                {order.refunds.map((r, i) => (
                  <li key={`${r.at}-${i}`} className="flex items-baseline justify-between gap-3 py-1.5">
                    <span className="min-w-0">
                      <span className="block font-medium">{r.reason}</span>
                      <time dateTime={r.at} className="text-xs tabular-nums text-ink-soft">
                        {formatDateTime(r.at)}
                      </time>
                    </span>
                    <span className="shrink-0 font-display font-bold tabular-nums">{formatVnd(r.amount)}</span>
                  </li>
                ))}
              </ul>
              <p className="mt-1.5 flex justify-between gap-3 border-t border-line pt-1.5 text-sm">
                <span className="text-ink-soft">{T.refundTotal}</span>
                <span className="font-semibold tabular-nums" data-testid="refund-total">
                  {formatVnd(refunded)}
                </span>
              </p>
            </>
          )}
        </div>
      </div>
    </Card>
  );
}

const ACTOR_STYLE: Record<ActorKind, { dot: string; chip: string }> = {
  system: { dot: "rounded-[0.2rem] bg-slate-deep", chip: "bg-slate-soft text-slate-deep" },
  customer: { dot: "rounded-full bg-sky-deep", chip: "bg-sky-soft text-sky-deep" },
  staff: { dot: "rounded-full bg-lagoon", chip: "bg-lagoon-soft text-lagoon-deep" },
};

/** Every status the order went through, oldest first, with who did it: the system, the customer, or the staff member by name. */
export function HistoryTimeline({ order }: { order: Order }) {
  const entries = historyEntries(order);
  return (
    <Card title={T.history}>
      <p className="mt-1 text-xs text-ink-soft">{T.historyNote}</p>
      <ol className="mt-3" data-testid="history">
        {entries.map((entry, index) => {
          const style = ACTOR_STYLE[entry.actorKind];
          return (
            <li key={entry.key} data-actor-kind={entry.actorKind} className="relative flex gap-3 pb-4 last:pb-0">
              {index < entries.length - 1 && <span aria-hidden="true" className="absolute left-[0.4rem] top-4 h-[calc(100%-0.5rem)] w-0.5 bg-line" />}
              <span aria-hidden="true" className={`relative mt-1 size-3.5 shrink-0 ${style.dot}`} />
              <div className="min-w-0 flex-1">
                <p className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5">
                  <span className="text-sm font-semibold">{entry.label}</span>
                  <time dateTime={entry.at} className="text-xs tabular-nums text-ink-soft">
                    {formatDateTime(entry.at)}
                  </time>
                </p>
                <p className="mt-0.5 text-xs text-ink-soft">
                  {T.by}{" "}
                  <span data-testid="history-actor" className={`rounded-full px-2 py-0.5 font-semibold ${style.chip}`}>
                    {entry.actor}
                  </span>
                </p>
                {entry.detail && <p className="mt-1 text-sm text-ink-soft">{entry.detail}</p>}
              </div>
            </li>
          );
        })}
      </ol>
    </Card>
  );
}

/** Why an order was refused for stock: requested against what was available, per line. */
export function ShortagesCard({ order }: { order: Order }) {
  if (!order.shortages?.length) return null;
  return (
    <Card title="Sản phẩm không đủ số lượng">
      <ul className="mt-2 divide-y divide-line text-sm">
        {order.shortages.map((s) => (
          <li key={`${s.productId}${s.variantSku ?? ""}`} className="flex items-baseline justify-between gap-3 py-2">
            <span className="min-w-0 font-medium">{s.name}</span>
            <span className="shrink-0 tabular-nums text-ink-soft">
              Yêu cầu {s.requested}, còn {s.available}
            </span>
          </li>
        ))}
      </ul>
    </Card>
  );
}
