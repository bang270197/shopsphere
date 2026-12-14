import type { ShippingFieldErrors, ShippingFormInput } from "../models/admin";
import { isIsoDate, vnDay } from "./orderList";

/**
 * The rules of the simulated shipping form (ticket 0022) as one pure function shared by the form and the adapter, so what the
 * form refuses and what the adapter refuses cannot drift. Nothing is generated: values are the staff member's, trimmed.
 */

export const CARRIER_MAX = 60;
export const TRACKING_MAX = 40;
export const SHIPPING_NOTE_MAX = 200;

export interface CheckedShipping {
  carrier: string;
  trackingCode: string;
  estimatedDelivery?: string;
  note?: string;
}

const MESSAGES = {
  carrier: "Chọn đơn vị vận chuyển hoặc nhập tên đơn vị khác.",
  carrierLong: `Tên đơn vị vận chuyển tối đa ${CARRIER_MAX} ký tự.`,
  tracking: "Nhập mã vận đơn.",
  trackingLong: `Mã vận đơn tối đa ${TRACKING_MAX} ký tự.`,
  dateFormat: "Ngày dự kiến giao không hợp lệ.",
  datePast: "Ngày dự kiến giao không được ở trong quá khứ.",
  noteLong: `Ghi chú tối đa ${SHIPPING_NOTE_MAX} ký tự.`,
} as const;

/**
 * Validates and normalises. `today` is the store day (`YYYY-MM-DD`); `keepDate` is the estimate already stored, which stays
 * valid even when it has since passed (editing the carrier of a late shipment must not force a new date).
 */
export function checkShipping(input: ShippingFormInput, today: string, keepDate?: string): { value: CheckedShipping } | { errors: ShippingFieldErrors["fields"] } {
  const errors: ShippingFieldErrors["fields"] = {};
  const carrier = (input.carrier ?? "").trim();
  const trackingCode = (input.trackingCode ?? "").trim();
  const estimatedDelivery = (input.estimatedDelivery ?? "").trim();
  const note = (input.note ?? "").trim();
  if (!carrier) errors.carrier = MESSAGES.carrier;
  else if (carrier.length > CARRIER_MAX) errors.carrier = MESSAGES.carrierLong;
  if (!trackingCode) errors.trackingCode = MESSAGES.tracking;
  else if (trackingCode.length > TRACKING_MAX) errors.trackingCode = MESSAGES.trackingLong;
  if (estimatedDelivery) {
    if (!isIsoDate(estimatedDelivery)) errors.estimatedDelivery = MESSAGES.dateFormat;
    else if (estimatedDelivery < today && estimatedDelivery !== keepDate) errors.estimatedDelivery = MESSAGES.datePast;
  }
  if (note.length > SHIPPING_NOTE_MAX) errors.note = MESSAGES.noteLong;
  if (Object.keys(errors).length > 0) return { errors };
  return { value: { carrier, trackingCode, ...(estimatedDelivery ? { estimatedDelivery } : {}), ...(note ? { note } : {}) } };
}

/** The store day (`YYYY-MM-DD`, Vietnam) of an instant in epoch milliseconds. */
export function storeDay(nowMs: number): string {
  return vnDay(new Date(nowMs).toISOString());
}
