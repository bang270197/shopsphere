import { shownPaymentStatus } from "@/lib/orderRules";
import type { Order, PaymentStatus } from "@/lib/models/order";

export type PaymentDisplay = { kind: "none" } | { kind: "status"; status: PaymentStatus };

/**
 * What the payment card shows. Order status and payment status stay independent: a COD order can be
 * CONFIRMED (or COMPLETED) while payment is still PENDING.
 *
 * `CANCELLED` and `REJECTED_OUT_OF_STOCK` orders whose payment never succeeded read "Không phát sinh thanh toán"
 * (the rule lives in `shownPaymentStatus`). An `EXPIRED` order keeps its payment badge (payment status EXPIRED)
 * because a payment was requested and lapsed.
 */
export function paymentDisplay(order: Pick<Order, "status" | "payment">): PaymentDisplay {
  const status = shownPaymentStatus(order);
  return status === null ? { kind: "none" } : { kind: "status", status };
}
