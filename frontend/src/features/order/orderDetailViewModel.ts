import { formatIsoDate } from "@/lib/format";
import { PAYMENT_METHOD_LABEL } from "@/lib/labels/vi";
import type { Order, OrderStatus, PaymentStatus, Refund } from "@/lib/models/order";
import { listSearchOf, trackingHref } from "./orderListUrl";
import { paymentDisplay, type PaymentDisplay } from "./paymentDisplay";
import { availableActions, orderStateViewModel, paymentContextNotes, refundedTotal, type OrderAction, type OrderStateViewModel } from "./orderStateViewModel";

/**
 * The order detail page (ticket 0014) as one pure function: `orderDetailViewModel(order, nowMs)`. It draws the five
 * information groups from the stored order snapshot only: the catalog, the address book and the clock never change
 * what a past order shows. The status banner is the 0011 view model; actions come from `availableActions`.
 */

/** Said before the order leaves the shop; never replaced by an invented carrier, code or date. */
export const SHIPPING_PENDING_NOTE = "Thông tin vận chuyển sẽ được cập nhật khi đơn hàng được giao cho đơn vị vận chuyển";
export const SHIPPING_MISSING_NOTE = "Cửa hàng chưa cập nhật thông tin đơn vị vận chuyển.";
export const REFUND_NONE_RECORDED = "Chưa có khoản hoàn tiền nào được ghi nhận.";

export interface GeneralInfo {
  code: string;
  placedAt: string;
  status: OrderStatus;
  payment: PaymentDisplay;
}

export interface DeliveryInfo {
  recipient: string;
  phone: string;
  /** "Nhà riêng", "Văn phòng"...: the label the customer gave the address when ordering. */
  addressLabel?: string;
  address: string;
  method?: string;
  /** Only what staff entered: carrier, tracking code, estimated delivery date. */
  rows: { label: string; value: string }[];
  /** Why there is nothing more to show yet, when that is worth saying. */
  note?: string;
}

export interface RefundInfo {
  entries: Refund[];
  totalRefunded: number;
  /** What the customer still has paid after the refunds. */
  remainingPaid: number;
  /** The payment says refunded but the order holds no refund record: say so rather than invent one. */
  missingRecords: boolean;
}

export interface PaymentInfo {
  methodLabel: string;
  display: PaymentDisplay;
  totals: { subtotal: number; shippingFee: number; discount: number; total: number };
  /** Lines about the payment itself (failed attempt, collected on delivery, COD amount due). */
  notes: string[];
  refund?: RefundInfo;
}

export interface OrderDetailViewModel {
  general: GeneralInfo;
  /** The 0011 status banner: headline, countdown, rejection table, late-payment notice, delivery progress. */
  state: OrderStateViewModel;
  itemCount: number;
  delivery: DeliveryInfo;
  payment: PaymentInfo;
  /** Pay, track, cancel and back-to-list (plus back-to-cart for a rejected order); nothing the rules disallow. */
  actions: OrderAction[];
}

/** Statuses an order passes before it leaves the shop: shipping details do not exist yet. */
const BEFORE_SHIPPING: readonly OrderStatus[] = ["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING"];
const REFUNDED_STATUSES: readonly PaymentStatus[] = ["REFUNDED", "PARTIALLY_REFUNDED"];

function deliveryInfo(order: Order): DeliveryInfo {
  const { shippingAddress: a, shipping } = order;
  const rows: DeliveryInfo["rows"] = [];
  if (shipping?.carrier) rows.push({ label: "Đơn vị vận chuyển", value: shipping.carrier });
  if (shipping?.trackingCode) rows.push({ label: "Mã vận đơn", value: shipping.trackingCode });
  if (shipping?.estimatedDelivery) rows.push({ label: "Dự kiến giao", value: formatIsoDate(shipping.estimatedDelivery) });
  let note: string | undefined;
  if (rows.length === 0) {
    if (BEFORE_SHIPPING.includes(order.status)) note = SHIPPING_PENDING_NOTE;
    else if (order.status === "SHIPPED" || order.status === "COMPLETED") note = SHIPPING_MISSING_NOTE;
  }
  return { recipient: a.recipient, phone: a.phone, addressLabel: a.label || undefined, address: a.fullAddress, method: shipping?.method || undefined, rows, note };
}

function refundInfo(order: Order): RefundInfo | undefined {
  const refunded = REFUNDED_STATUSES.includes(order.payment.status);
  if (!refunded && order.refunds.length === 0) return undefined;
  const totalRefunded = refundedTotal(order);
  return {
    entries: order.refunds,
    totalRefunded,
    remainingPaid: Math.max(0, order.payment.amount - totalRefunded),
    missingRecords: order.refunds.length === 0,
  };
}

export function orderDetailViewModel(order: Order, nowMs: number, options: { listHref?: string } = {}): OrderDetailViewModel {
  const display = paymentDisplay(order);
  const notes = paymentContextNotes(order);
  return {
    general: { code: order.code, placedAt: order.placedAt, status: order.status, payment: display },
    state: orderStateViewModel(order, nowMs),
    itemCount: order.lines.reduce((s, l) => s + l.quantity, 0),
    delivery: deliveryInfo(order),
    payment: {
      methodLabel: PAYMENT_METHOD_LABEL[order.payment.method],
      display,
      totals: { subtotal: order.subtotal, shippingFee: order.shippingFee, discount: order.discount, total: order.total },
      notes,
      refund: refundInfo(order),
    },
    // Shopping on is not an order action (Owner's list: track, cancel, pay again, back to the list).
    actions: availableActions(order, nowMs, { ...options, trackHref: trackingHref(order.code, listSearchOf(options.listHref)) }).filter((a) => a.id !== "continue-shopping"),
  };
}
