import { formatIsoDate } from "@/lib/format";
import { DELIVERY_STAGE_DESCRIPTION, DELIVERY_STEP_STATE_LABEL, ORDER_STATUS_LABEL, TRACKING } from "@/lib/labels/vi";
import type { Order } from "@/lib/models/order";
import { deliverySteps, orderStateViewModel, shippingDetails, timeOf, type DeliveryStepState, type OrderStateViewModel } from "./orderStateViewModel";

/**
 * The tracking screen (ticket 0015) as one pure function: `trackingViewModel(order, nowMs)`. It adds nothing to the
 * business rules: the banner is the 0011 view model, the steps are the 0011 `deliverySteps` (drawn only once the
 * order really entered processing, never derived from payment) with their descriptions, and every time comes from
 * the order's status history. Shipping details appear only when staff entered them; nothing is generated.
 */

export interface TrackingStep {
  stage: 1 | 2 | 3 | 4;
  label: string;
  description: string;
  state: DeliveryStepState;
  stateLabel: string;
  /** ISO time from the status history; absent when the stage is not reached (never an estimate). */
  at?: string;
}

/** The end of a cancelled order that had been processed: replaces every upcoming step. */
export interface TrackingTerminal {
  kind: "cancelled" | "expired";
  label: string;
  at?: string;
  /** "Bạn đã hủy đơn hàng" / "Cửa hàng đã hủy đơn hàng". */
  who?: string;
  reason?: string;
}

export interface ShippingRow {
  label: string;
  value: string;
  /** Offered with a "Sao chép" button (the tracking code). */
  copyable?: boolean;
}

export interface TrackingViewModel {
  code: string;
  /** The 0011 state banner; its actions are reduced to paying (only while the hold is valid). */
  banner: OrderStateViewModel;
  /** Present only when the order entered processing. */
  steps?: TrackingStep[];
  terminal?: TrackingTerminal;
  /** "Lịch sử cập nhật": the order's actual history, for every order that has no delivery progress. */
  history?: { label: string; at: string }[];
  /** Shipping card; `rows` is empty when staff have entered nothing. */
  shipping?: { rows: ShippingRow[] };
  /** Said in a polite live region when it changes: the stage the order is at. */
  announcement: string;
}

function terminalOf(order: Order): TrackingTerminal | undefined {
  if (order.status === "CANCELLED") {
    const who = order.cancelledBy === "staff" ? TRACKING.cancelledByStaff : order.cancelledBy === "customer" ? TRACKING.cancelledByCustomer : TRACKING.cancelledUnknown;
    return { kind: "cancelled", label: ORDER_STATUS_LABEL.CANCELLED, at: order.cancelledAt ?? timeOf(order, "CANCELLED"), who, ...(order.cancelReason ? { reason: order.cancelReason } : {}) };
  }
  if (order.status === "EXPIRED") {
    return { kind: "expired", label: ORDER_STATUS_LABEL.EXPIRED, at: timeOf(order, "EXPIRED"), ...(order.expiredReason === "HOLD_LAPSED" ? { reason: TRACKING.expiredReason } : {}) };
  }
  return undefined;
}

function shippingRows(order: Order): ShippingRow[] {
  const s = shippingDetails(order.shipping);
  const rows: ShippingRow[] = [];
  if (s.carrier) rows.push({ label: "Đơn vị vận chuyển", value: s.carrier });
  if (s.trackingCode) rows.push({ label: "Mã vận đơn", value: s.trackingCode, copyable: true });
  if (s.estimatedDelivery) rows.push({ label: "Dự kiến giao", value: formatIsoDate(s.estimatedDelivery) });
  return rows;
}

export function trackingViewModel(order: Order, nowMs: number): TrackingViewModel {
  const state = orderStateViewModel(order, nowMs);
  const base = deliverySteps(order);
  const steps: TrackingStep[] | undefined = base?.map((s) => ({
    stage: s.stage,
    label: s.label,
    description: DELIVERY_STAGE_DESCRIPTION[s.stage],
    state: s.state,
    stateLabel: DELIVERY_STEP_STATE_LABEL[s.state],
    at: s.at,
  }));
  const terminal = steps ? terminalOf(order) : undefined;

  // Only paying is offered here; viewing the order and going back are the header links.
  const banner: OrderStateViewModel = { ...state, actions: state.actions.filter((a) => a.id === "pay") };
  if (order.status === "EXPIRED") {
    const end = terminalOf(order);
    banner.notes = [...(end?.reason ? [`Lý do: ${end.reason}.`] : []), TRACKING.expiredNote];
  }

  const rows = shippingRows(order);
  const shippedOrDone = order.status === "SHIPPED" || order.status === "COMPLETED";
  const shipping = shippedOrDone || (order.status === "PROCESSING" && rows.length > 0) ? { rows } : undefined;

  const current = steps?.find((s) => s.state === "current");
  const announcement = current ? `${TRACKING.stageChanged}: ${current.label}.` : `${TRACKING.statusChanged}: ${state.headline}.`;

  return {
    code: order.code,
    banner,
    ...(steps ? { steps } : { history: order.statusHistory.map((h) => ({ label: ORDER_STATUS_LABEL[h.status], at: h.at })) }),
    ...(terminal ? { terminal } : {}),
    ...(shipping ? { shipping } : {}),
    announcement,
  };
}
