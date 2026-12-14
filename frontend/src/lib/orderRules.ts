import type { Order, OrderStatus, PaymentStatus } from "./models/order";

/**
 * Small pure rules about an order that more than one layer needs (the adapter filters by them, the list,
 * detail and tracking screens draw by them), kept here so they cannot drift apart.
 */

/**
 * Orders that have a lifecycle worth tracking (ticket 0013): everything except an order still being
 * checked for stock and one refused for lack of stock, which never got a lifecycle to follow.
 */
const TRACKABLE_STATUSES: readonly OrderStatus[] = ["PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED"];

/** Whether "Theo dõi đơn hàng" is offered. The one decision shared by the list, the detail and the tracking screens. */
export function canTrackOrder(order: Pick<Order, "status">): boolean {
  return TRACKABLE_STATUSES.includes(order.status);
}

/** Orders that end without money ever moving show "Không phát sinh thanh toán" instead of a payment badge. */
const NO_PAYMENT_ORDER_STATUSES: readonly OrderStatus[] = ["CANCELLED", "REJECTED_OUT_OF_STOCK"];

/**
 * The payment status a customer is shown for an order, or `null` when no payment ever took place on an order
 * that ended unpaid (cancelled or refused while the payment was still pending). Filtering by payment status
 * uses this, so a filter never returns an order whose card shows a different payment state.
 */
export function shownPaymentStatus(order: Pick<Order, "status" | "payment">): PaymentStatus | null {
  if (NO_PAYMENT_ORDER_STATUSES.includes(order.status) && order.payment.status === "PENDING") return null;
  return order.payment.status;
}
