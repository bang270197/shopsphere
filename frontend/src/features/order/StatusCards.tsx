import { useId } from "react";
import { formatDateTime } from "@/lib/format";
import { ORDER_STATUS_HEADING, PAYMENT_METHOD_LABEL, PAYMENT_STATUS_HEADING } from "@/lib/labels/vi";
import type { Order } from "@/lib/models/order";
import { OrderStatusBadge, PaymentStatusBadge } from "./StatusBadges";

const card = "rounded-slot bg-shell p-4 ring-1 ring-line";

/** Order status in its own card under its own heading (Owner rule 1). Never merged with the payment status. */
export function OrderStatusCard({ order }: { order: Pick<Order, "status" | "placedAt"> }) {
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className={card}>
      <h2 id={headingId} className="font-display text-base font-semibold">
        {ORDER_STATUS_HEADING}
      </h2>
      <div className="mt-2">
        <OrderStatusBadge status={order.status} />
      </div>
      <p className="mt-3 text-sm text-ink-soft">
        Đặt lúc <span className="font-medium text-ink">{formatDateTime(order.placedAt)}</span>
      </p>
    </section>
  );
}

/** Payment status in its own card: the badge as stored, the method and the lines the view model supplies. */
export function PaymentStatusCard({ order, notes }: { order: Pick<Order, "status" | "payment">; notes: string[] }) {
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className={card}>
      <h2 id={headingId} className="font-display text-base font-semibold">
        {PAYMENT_STATUS_HEADING}
      </h2>
      <div className="mt-2">
        <PaymentStatusBadge order={order} />
      </div>
      <p className="mt-3 text-sm text-ink-soft">
        Phương thức: <span className="font-medium text-ink">{PAYMENT_METHOD_LABEL[order.payment.method]}</span>
      </p>
      {notes.map((note) => (
        <p key={note} className="mt-1.5 text-sm text-ink-soft">
          {note}
        </p>
      ))}
    </section>
  );
}
