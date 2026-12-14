import { NO_PAYMENT_LABEL, ORDER_STATUS_LABEL, PAYMENT_STATUS_LABEL } from "@/lib/labels/vi";
import type { Order, OrderStatus, PaymentStatus } from "@/lib/models/order";
import { paymentDisplay, type PaymentDisplay } from "./paymentDisplay";

type Tone = "wait" | "good" | "bad" | "muted" | "info";

const TONE: Record<Tone, string> = {
  wait: "bg-amber-soft text-amber-deep",
  good: "bg-lagoon-soft text-lagoon-deep",
  bad: "bg-sale-soft text-sale-deep",
  muted: "bg-slate-soft text-slate-deep",
  info: "bg-sky-soft text-sky-deep",
};

const ORDER_TONE: Record<OrderStatus, Tone> = {
  PENDING_INVENTORY: "wait",
  PENDING_PAYMENT: "wait",
  CONFIRMED: "good",
  PROCESSING: "good",
  SHIPPED: "good",
  COMPLETED: "good",
  CANCELLED: "muted",
  EXPIRED: "muted",
  REJECTED_OUT_OF_STOCK: "bad",
};

const PAYMENT_TONE: Record<PaymentStatus, Tone> = {
  PENDING: "wait",
  SUCCEEDED: "good",
  EXPIRED: "muted",
  REFUNDED: "info",
  PARTIALLY_REFUNDED: "info",
};

/** "sm" is the dense back-office size (0021); the storefront uses the default. */
export type BadgeSize = "md" | "sm";

const SIZE: Record<BadgeSize, string> = { md: "gap-2 px-3 py-1 text-sm", sm: "gap-1.5 whitespace-nowrap px-2.5 py-0.5 text-xs" };

function Pill({ tone, size = "md", children }: { tone: Tone; size?: BadgeSize; children: string }) {
  return (
    <span className={`inline-flex items-center rounded-full font-semibold ${SIZE[size]} ${TONE[tone]}`}>
      <span aria-hidden="true" className="size-2 rounded-full bg-current" />
      {children}
    </span>
  );
}

/** The order's own status; never combined with the payment status. */
export function OrderStatusBadge({ status, size }: { status: OrderStatus; size?: BadgeSize }) {
  return (
    <Pill tone={ORDER_TONE[status]} size={size}>
      {ORDER_STATUS_LABEL[status]}
    </Pill>
  );
}

/** The payment's own status, or the "no payment took place" note for orders that ended unpaid. */
export function PaymentStatusBadge({ order, size }: { order: Pick<Order, "status" | "payment">; size?: BadgeSize }) {
  return <PaymentDisplayBadge display={paymentDisplay(order)} size={size} />;
}

/** The same badge from an already decided display (the detail view model carries it). */
export function PaymentDisplayBadge({ display, size = "md" }: { display: PaymentDisplay; size?: BadgeSize }) {
  if (display.kind === "none") return <span className={`${size === "sm" ? "text-xs" : "text-sm"} font-medium text-ink-soft`}>{NO_PAYMENT_LABEL}</span>;
  return (
    <Pill tone={PAYMENT_TONE[display.status]} size={size}>
      {PAYMENT_STATUS_LABEL[display.status]}
    </Pill>
  );
}
