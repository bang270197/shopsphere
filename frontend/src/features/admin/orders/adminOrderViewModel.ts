import { formatDateTime, formatIsoDate } from "@/lib/format";
import { ORDER_STATUS_LABEL } from "@/lib/labels/vi";
import { ORDER_ADMIN } from "@/lib/labels/admin";
import { FULFILMENT_ADMIN } from "@/lib/labels/fulfilment";
import { CUSTOMER_ACTOR, SYSTEM_ACTOR, UNKNOWN_STAFF_ACTOR } from "@/lib/api/orderEngine";
import type { Order, OrderStatus, PaymentAttemptResult, StatusChange } from "@/lib/models/order";

/**
 * What the admin order page shows beyond the shared customer pieces (ticket 0021): the items summary, the status history with
 * its actor, the payment ledger (attempts, refunds, COD collection) and the staff-entered shipping rows. Pure functions over the
 * stored order; nothing is invented and no code is ever shown (labels only).
 */

const T = ORDER_ADMIN;

/** "Tên sản phẩm và N sản phẩm khác" (first line plus the number of other lines). */
export function itemsSummary(order: Pick<Order, "lines">): string {
  const [first, ...rest] = order.lines;
  return T.itemsSummary(first?.name ?? "", rest.length);
}

export function unitCount(order: Pick<Order, "lines">): number {
  return order.lines.reduce((sum, line) => sum + line.quantity, 0);
}

export type ActorKind = "system" | "customer" | "staff";

export interface HistoryEntry {
  key: string;
  /** Absent on a staff action that is not a status change (shipping edit, COD collection; 0022). */
  status?: OrderStatus;
  label: string;
  at: string;
  actor: string;
  actorKind: ActorKind;
  /** The reason recorded with a cancellation. */
  detail?: string;
}

/** The actor of a history entry written before actors were kept: derived from what the status means. */
function derivedActor(order: Order, entry: StatusChange): string {
  switch (entry.status) {
    case "PENDING_INVENTORY":
      return CUSTOMER_ACTOR;
    case "PENDING_PAYMENT":
    case "CONFIRMED":
    case "EXPIRED":
    case "REJECTED_OUT_OF_STOCK":
      return SYSTEM_ACTOR;
    case "CANCELLED":
      return order.cancelledBy === "customer" ? CUSTOMER_ACTOR : UNKNOWN_STAFF_ACTOR;
    default:
      return UNKNOWN_STAFF_ACTOR;
  }
}

function kindOf(actor: string): ActorKind {
  return actor === SYSTEM_ACTOR ? "system" : actor === CUSTOMER_ACTOR ? "customer" : "staff";
}

/** The status history, oldest first, each entry with who did it. Staff names appear here only; customer screens never read `by`. */
export function historyEntries(order: Order): HistoryEntry[] {
  const statuses = order.statusHistory.map((entry, index): HistoryEntry => {
    const actor = entry.by ?? derivedActor(order, entry);
    return {
      key: `${entry.status}-${entry.at}-${index}`,
      status: entry.status,
      label: ORDER_STATUS_LABEL[entry.status],
      at: entry.at,
      actor,
      actorKind: kindOf(actor),
      ...(entry.status === "CANCELLED" && order.cancelReason ? { detail: T.detail.cancelReason(order.cancelReason) } : {}),
    };
  });
  const activities = (order.activity ?? []).map(
    (a, index): HistoryEntry => ({
      key: `${a.kind}-${a.at}-${index}`,
      label: FULFILMENT_ADMIN.history[a.kind === "COD_COLLECTED" ? "codCollected" : "shippingEdited"],
      at: a.at,
      actor: a.by,
      actorKind: kindOf(a.by),
      ...(a.detail ? { detail: a.detail } : {}),
    }),
  );
  // Stable sort: at the same instant the status change comes first, then what staff did with it.
  return [...statuses, ...activities].sort((x, y) => Date.parse(x.at) - Date.parse(y.at));
}

export interface AttemptRow {
  at: string;
  label: string;
  result: PaymentAttemptResult;
}

export function attemptRows(order: Pick<Order, "payment">): AttemptRow[] {
  return order.payment.attempts.map((a) => ({ at: a.at, result: a.result, label: T.attemptLabel[a.result] }));
}

/**
 * The line staff read about the money still to come or missing, or `undefined`. COD shows "Chờ thu tiền khi giao hàng" until it is
 * collected (collection itself is recorded at completion, 0022); Mock Payment awaiting payment shows how long the hold lasts.
 */
export function collectionNote(order: Order): string | undefined {
  const { payment } = order;
  if (payment.method === "COD" && payment.status === "PENDING") {
    if (order.status === "COMPLETED") return T.detail.collectMissing;
    if (order.status === "CONFIRMED" || order.status === "PROCESSING" || order.status === "SHIPPED" || order.status === "PENDING_INVENTORY") return T.detail.collectNote;
  }
  if (payment.method === "MOCK_PAYMENT" && payment.status === "PENDING" && order.status === "PENDING_PAYMENT" && order.expiresAt) return T.detail.holdUntil(formatDateTime(order.expiresAt));
  return undefined;
}

/** Only what staff entered about the delivery (carrier, tracking code, estimate, and the internal note the customer never sees); empty when nothing was entered. The shipping method is set at placement and is shown separately. */
export function shippingRows(order: Pick<Order, "shipping">): { label: string; value: string }[] {
  const rows: { label: string; value: string }[] = [];
  const s = order.shipping;
  if (s?.carrier) rows.push({ label: T.detail.carrier, value: s.carrier });
  if (s?.trackingCode) rows.push({ label: T.detail.tracking, value: s.trackingCode });
  if (s?.estimatedDelivery) rows.push({ label: T.detail.estimate, value: formatIsoDate(s.estimatedDelivery) });
  if (s?.note) rows.push({ label: T.detail.shippingNote, value: s.note });
  return rows;
}

/** Total of the refunds recorded on the order. */
export function refundedAmount(order: Pick<Order, "refunds">): number {
  return order.refunds.reduce((sum, r) => sum + r.amount, 0);
}
