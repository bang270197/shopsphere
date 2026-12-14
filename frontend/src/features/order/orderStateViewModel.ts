import { formatDateTime, formatVnd } from "@/lib/format";
import { DELIVERY_STAGE_LABEL, ORDER_ACTION_LABEL, ORDER_STATUS_LABEL } from "@/lib/labels/vi";
import type { Order, OrderStatus, ShippingInfo, StockShortage } from "@/lib/models/order";
import { canTrackOrder } from "@/lib/orderRules";

/**
 * The ten order-state screens (ticket 0011) as one pure function: `orderStateViewModel(order, nowMs)`.
 * Every order, in every status and payment combination, maps to exactly one state. The view model decides
 * what is shown (headline, countdown, delivery progress, actions); components only draw it, so the order
 * detail (0014), tracking (0015) and the result view all agree. No business rule is decided here: the
 * statuses and the hold come from the order as the adapter stored it.
 *
 * Owner rules: (1) order and payment status are separate; (2) delivery is never inferred from payment;
 * (3) delivery progress only once the order really entered processing; (4) no review / return / complaint.
 */

export type OrderStateId =
  | "checking-stock"
  | "awaiting-payment"
  | "payment-failed"
  | "expired"
  | "rejected"
  | "confirmed"
  | "processing"
  | "shipped"
  | "completed"
  | "cancelled";

/** Catalogue number, 1 to 10, in the Owner's order. */
export const ORDER_STATE_NUMBER: Record<OrderStateId, number> = {
  "checking-stock": 1,
  "awaiting-payment": 2,
  "payment-failed": 3,
  expired: 4,
  rejected: 5,
  confirmed: 6,
  processing: 7,
  shipped: 8,
  completed: 9,
  cancelled: 10,
};

export type StateIconName = "spinner" | "hourglass" | "warning" | "clock-off" | "box-x" | "check" | "package" | "truck" | "check-double" | "x-circle";
export type StateTone = "neutral" | "amber" | "red-soft" | "muted-red" | "red" | "lagoon" | "lagoon-deep" | "neutral-red";

export type DeliveryStepState = "done" | "current" | "upcoming";
export interface DeliveryStep {
  stage: 1 | 2 | 3 | 4;
  label: string;
  state: DeliveryStepState;
  /** ISO time from the order's status history; absent when not reached (never an estimate). */
  at?: string;
}

export interface HoldCountdown {
  /** ISO end of the hold. */
  expiresAt: string;
  remainingMs: number;
}

export type OrderActionId = "pay" | "cancel" | "track" | "back-to-cart" | "back-to-orders" | "continue-shopping";
export interface OrderAction {
  id: OrderActionId;
  label: string;
  /** Links navigate; buttons run something (cancel opens the confirmation). */
  kind: "link" | "button";
  href?: string;
  emphasis: "primary" | "secondary" | "quiet";
}

export interface ShippingDetails {
  carrier?: string;
  trackingCode?: string;
  /** ISO date. */
  estimatedDelivery?: string;
}

export interface OrderStateViewModel {
  state: OrderStateId;
  number: number;
  icon: StateIconName;
  tone: StateTone;
  headline: string;
  detail?: string;
  /** Extra plain lines under the detail. */
  notes: string[];
  countdown?: HoldCountdown;
  /** A success that arrived after the order lapsed: ignored, refunded (simulated). */
  latePaymentNotice?: string;
  /** State 5: why the order was refused, per line. */
  shortages?: StockShortage[];
  /** Present only when the order really entered processing; for a cancelled order only the stages it reached. */
  deliveryProgress?: DeliveryStep[];
  /** A cancelled order that never reached processing: a plain "Lịch sử cập nhật", never a delivery progress. */
  history?: { label: string; at: string }[];
  /** Only what staff entered; present for shipped and completed orders (may be empty). */
  shipping?: ShippingDetails;
  /** Lines for the payment card, besides its badge. */
  paymentNotes: string[];
  actions: OrderAction[];
}

const STAGE_STATUS: Record<1 | 2 | 3 | 4, OrderStatus> = { 1: "CONFIRMED", 2: "PROCESSING", 3: "SHIPPED", 4: "COMPLETED" };
const STAGES = [1, 2, 3, 4] as const;
const PROCESSING_AND_LATER: readonly OrderStatus[] = ["PROCESSING", "SHIPPED", "COMPLETED"];

/** True once the order really entered processing (its history shows PROCESSING or later), cancelled or not. */
export function hasEnteredProcessing(order: Pick<Order, "status" | "statusHistory">): boolean {
  return PROCESSING_AND_LATER.includes(order.status) || order.statusHistory.some((h) => PROCESSING_AND_LATER.includes(h.status));
}

export function timeOf(order: Order, status: OrderStatus): string | undefined {
  for (let i = order.statusHistory.length - 1; i >= 0; i -= 1) if (order.statusHistory[i].status === status) return order.statusHistory[i].at;
  return undefined;
}

/** The delivery steps to draw, or `undefined` when the order never entered processing (Owner rule 3). */
export function deliverySteps(order: Order): DeliveryStep[] | undefined {
  if (!hasEnteredProcessing(order)) return undefined;
  if (order.status === "CANCELLED") {
    // Only what was actually reached; nothing upcoming is drawn for a cancelled order.
    return STAGES.filter((s) => order.statusHistory.some((h) => h.status === STAGE_STATUS[s])).map((stage) => ({
      stage,
      label: DELIVERY_STAGE_LABEL[stage],
      state: "done" as const,
      at: timeOf(order, STAGE_STATUS[stage]),
    }));
  }
  const current = STAGES.find((s) => STAGE_STATUS[s] === order.status) ?? 1;
  return STAGES.map((stage) => {
    const completed = order.status === "COMPLETED" || stage < current;
    const state: DeliveryStepState = completed ? "done" : stage === current ? "current" : "upcoming";
    return { stage, label: DELIVERY_STAGE_LABEL[stage], state, at: state === "upcoming" ? undefined : timeOf(order, STAGE_STATUS[stage]) };
  });
}

function lastAttempt(order: Order) {
  return order.payment.attempts[order.payment.attempts.length - 1];
}

/** Money returned so far, from the stored refunds (never from the payment status). */
export function refundedTotal(order: Pick<Order, "refunds">): number {
  return order.refunds.reduce((s, r) => s + r.amount, 0);
}

/** Lines for the payment card (besides the badge) and the refunds. They restate what is stored; nothing is inferred. */
function paymentNotes(order: Order): string[] {
  const notes = paymentContextNotes(order);
  for (const refund of order.refunds) notes.push(`Đã hoàn ${formatVnd(refund.amount)} lúc ${formatDateTime(refund.at)} (mô phỏng).`);
  if (order.payment.status === "PARTIALLY_REFUNDED") notes.push(`Số tiền còn lại sau hoàn tiền: ${formatVnd(order.payment.amount - refundedTotal(order))}.`);
  return notes;
}

/** The payment notes that are not about refunds (the detail page draws refunds as their own block). */
export function paymentContextNotes(order: Order): string[] {
  const { payment } = order;
  const notes: string[] = [];
  const failed = [...payment.attempts].reverse().find((a) => a.result === "FAILED");
  if (failed && (payment.status === "PENDING" || payment.status === "EXPIRED")) {
    notes.push(`Lần thanh toán gần nhất không thành công lúc ${formatDateTime(failed.at)}.`);
  }
  if (payment.paidAt && (payment.status === "SUCCEEDED" || payment.status === "REFUNDED" || payment.status === "PARTIALLY_REFUNDED")) {
    notes.push(payment.method === "COD" ? `Đã thu tiền khi nhận hàng lúc ${formatDateTime(payment.paidAt)}.` : `Thanh toán lúc ${formatDateTime(payment.paidAt)}.`);
  }
  if (payment.method === "COD" && payment.status === "PENDING") {
    if (order.status === "COMPLETED") notes.push("Cửa hàng chưa ghi nhận khoản thu tiền khi nhận hàng.");
    else if (order.status === "CONFIRMED" || order.status === "PROCESSING" || order.status === "SHIPPED") {
      notes.push(`Thanh toán khi nhận hàng — số tiền cần thanh toán: ${formatVnd(payment.amount)}.`);
    }
  }
  return notes;
}

/** The late-payment notice belongs to an expired order (state 4): a success after the hold lapsed is ignored and refunded (simulated). */
function latePaymentNotice(order: Order): string | undefined {
  if (order.status !== "EXPIRED") return undefined;
  const late = [...order.payment.attempts].reverse().find((a) => a.result === "LATE_IGNORED");
  if (!late) return undefined;
  return `Một giao dịch thanh toán thành công đến lúc ${formatDateTime(late.at)}, sau khi đơn hàng không còn hiệu lực, nên không được ghi nhận. Số tiền sẽ được hoàn lại (mô phỏng).`;
}

function cancelDetail(order: Order): { detail: string; notes: string[] } {
  const who = order.cancelledBy === "staff" ? "Cửa hàng đã hủy đơn hàng" : order.cancelledBy === "customer" ? "Bạn đã hủy đơn hàng" : "Đơn hàng đã được hủy";
  const detail = order.cancelledAt ? `${who} lúc ${formatDateTime(order.cancelledAt)}.` : `${who}.`;
  return { detail, notes: order.cancelReason ? [`Lý do: ${order.cancelReason}`] : [] };
}

const link = (id: OrderActionId, label: string, href: string, emphasis: OrderAction["emphasis"]): OrderAction => ({ id, label, kind: "link", href, emphasis });

/**
 * The actions an order may offer right now. Hidden, never disabled: an action not allowed by the business
 * rules is simply absent. Only the Owner's list exists: pay, cancel, track, plus plain navigation.
 * "Track" follows the shared `canTrackOrder` (0013), so the list, detail and tracking screens agree.
 */
export function availableActions(order: Order, nowMs: number, options: { listHref?: string; /** The tracking link; carries the list filters (`?from=`) when the customer came from a filtered list. */ trackHref?: string } = {}): OrderAction[] {
  const actions: OrderAction[] = [];
  const holdValid = order.expiresAt !== undefined && Date.parse(order.expiresAt) > nowMs;
  if (order.status === "PENDING_PAYMENT" && order.payment.status === "PENDING" && order.payment.method === "MOCK_PAYMENT" && holdValid) {
    const label = order.payment.attempts.length > 0 ? ORDER_ACTION_LABEL.payAgain : ORDER_ACTION_LABEL.payNow;
    actions.push(link("pay", label, `/thanh-toan/cong-thanh-toan/${order.code}`, "primary"));
  }
  if (canTrackOrder(order)) {
    actions.push(link("track", ORDER_ACTION_LABEL.track, options.trackHref ?? `/don-hang/${order.code}/theo-doi`, "primary"));
  }
  const cancellable = order.status === "CONFIRMED" || (order.status === "PENDING_PAYMENT" && holdValid);
  if (cancellable) actions.push({ id: "cancel", label: ORDER_ACTION_LABEL.cancel, kind: "button", emphasis: "secondary" });
  if (order.status === "REJECTED_OUT_OF_STOCK") actions.push(link("back-to-cart", ORDER_ACTION_LABEL.backToCart, "/gio-hang", "primary"));
  actions.push(link("back-to-orders", ORDER_ACTION_LABEL.backToOrders, options.listHref ?? "/don-hang", "quiet"));
  actions.push(link("continue-shopping", ORDER_ACTION_LABEL.continueShopping, "/", "quiet"));
  return actions;
}

/** Only the fields staff entered; nothing is generated. */
export function shippingDetails(shipping: ShippingInfo | undefined): ShippingDetails {
  const out: ShippingDetails = {};
  if (shipping?.carrier) out.carrier = shipping.carrier;
  if (shipping?.trackingCode) out.trackingCode = shipping.trackingCode;
  if (shipping?.estimatedDelivery) out.estimatedDelivery = shipping.estimatedDelivery;
  return out;
}

export function orderStateViewModel(order: Order, nowMs: number): OrderStateViewModel {
  const common = { notes: [] as string[], paymentNotes: paymentNotes(order), actions: availableActions(order, nowMs), latePaymentNotice: latePaymentNotice(order) };
  const make = (state: OrderStateId, icon: StateIconName, tone: StateTone, headline: string, extra: Partial<OrderStateViewModel> = {}): OrderStateViewModel => ({
    state,
    number: ORDER_STATE_NUMBER[state],
    icon,
    tone,
    headline,
    ...common,
    ...extra,
  });
  const countdown: HoldCountdown | undefined = order.expiresAt ? { expiresAt: order.expiresAt, remainingMs: Math.max(0, Date.parse(order.expiresAt) - nowMs) } : undefined;

  switch (order.status) {
    case "PENDING_INVENTORY":
      return make("checking-stock", "spinner", "neutral", "Đang kiểm tra tồn kho", { detail: "Chúng tôi đang kiểm tra và giữ hàng cho bạn. Vui lòng chờ trong giây lát." });
    case "PENDING_PAYMENT": {
      if (lastAttempt(order)?.result === "FAILED") {
        const minutes = countdown ? Math.ceil(countdown.remainingMs / 60_000) : 0;
        return make("payment-failed", "warning", "red-soft", "Thanh toán không thành công", {
          detail: minutes > 0 ? `Đơn hàng vẫn được giữ trong ${minutes} phút, bạn có thể thanh toán lại.` : "Thời gian giữ hàng đã kết thúc. Đang cập nhật đơn hàng.",
          notes: ["Đơn hàng chưa được xác nhận cho đến khi thanh toán thành công."],
          countdown,
        });
      }
      return make("awaiting-payment", "hourglass", "amber", "Đơn hàng đang chờ thanh toán", {
        detail: "Đơn hàng chỉ được xác nhận sau khi thanh toán thành công.",
        notes: order.expiresAt ? [`Hàng được giữ cho bạn đến ${formatDateTime(order.expiresAt)}.`] : [],
        countdown,
      });
    }
    case "EXPIRED":
      return make("expired", "clock-off", "muted-red", "Đơn hàng đã hết hạn", { detail: "Thanh toán đã hết hạn. Hàng đã được nhả về kho." });
    case "REJECTED_OUT_OF_STOCK":
      return make("rejected", "box-x", "red", "Không thể đặt hàng do không đủ tồn kho", {
        detail: "Một số sản phẩm không còn đủ số lượng. Bạn chưa bị tính tiền.",
        shortages: order.shortages ?? [],
      });
    case "CONFIRMED": {
      const paid = order.payment.status === "SUCCEEDED" || order.payment.status === "REFUNDED" || order.payment.status === "PARTIALLY_REFUNDED";
      const detail = paid ? "Thanh toán thành công — cảm ơn bạn" : order.payment.method === "COD" ? "Bạn sẽ thanh toán khi nhận hàng" : undefined;
      return make("confirmed", "check", "lagoon", "Đặt hàng thành công", { detail, notes: ["Cửa hàng sẽ sớm bắt đầu xử lý đơn hàng."] });
    }
    case "PROCESSING":
      return make("processing", "package", "lagoon", "Đơn hàng đang được xử lý", {
        detail: "Cửa hàng đang kiểm tra và đóng gói sản phẩm cho bạn.",
        deliveryProgress: deliverySteps(order),
      });
    case "SHIPPED":
      return make("shipped", "truck", "lagoon", "Đơn hàng đang được giao", {
        detail: "Đơn hàng đã được bàn giao cho đơn vị vận chuyển.",
        deliveryProgress: deliverySteps(order),
        shipping: shippingDetails(order.shipping),
      });
    case "COMPLETED":
      return make("completed", "check-double", "lagoon-deep", "Đơn hàng đã hoàn thành", {
        detail: "Cảm ơn bạn đã mua sắm tại ShopSphere.",
        deliveryProgress: deliverySteps(order),
        shipping: shippingDetails(order.shipping),
      });
    case "CANCELLED": {
      const { detail, notes } = cancelDetail(order);
      const steps = deliverySteps(order);
      return make("cancelled", "x-circle", "neutral-red", "Đơn hàng đã hủy", {
        detail,
        notes,
        ...(steps ? { deliveryProgress: steps } : { history: order.statusHistory.map((h) => ({ label: ORDER_STATUS_LABEL[h.status], at: h.at })) }),
      });
    }
  }
}
