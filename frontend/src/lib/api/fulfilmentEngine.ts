import { formatIsoDate } from "../format";
import type { CompleteDeliveryInput, ShippingFieldErrors, ShippingFormInput } from "../models/admin";
import type { Order, OrderActivity, OrderStatus } from "../models/order";
import { commerceError } from "./commerceErrors";
import { checkShipping, storeDay, type CheckedShipping } from "./fulfilmentRules";
import type { MockDb } from "./mockDb";
import { DEFAULT_SHIPPING_METHOD } from "./pricing";
import { advanceOrder, findOrder, type StaffStepOptions } from "./orderEngine";
import type { CatalogReader } from "./runtime";

/**
 * The staff steps of the fulfilment screen (ticket 0022), built on `advanceOrder` (stale-state refusal with `expectedFrom`, `strict`,
 * the actor in the status history, on-hand falling only at SHIPPED with its stock movement). All of them run on a draft `MockDb`.
 * A refusal because the order moved on is always `ILLEGAL_TRANSITION` and is checked before any field validation.
 */

type Options = Required<Pick<StaffStepOptions, "actor">> & { expectedFrom?: OrderStatus };

function staleError(order: Order, to: OrderStatus) {
  return commerceError("ILLEGAL_TRANSITION", "Đơn hàng vừa được cập nhật nên không thể thực hiện thao tác này.", { from: order.status, to });
}

function invalid(fields: ShippingFieldErrors["fields"]) {
  return commerceError("VALIDATION_FAILED", "Vui lòng kiểm tra lại các trường được đánh dấu.", { fields } satisfies ShippingFieldErrors);
}

function logActivity(order: Order, activity: OrderActivity): void {
  (order.activity ??= []).push(activity);
}

/** CONFIRMED to PROCESSING ("Bắt đầu chuẩn bị"). */
export function startPreparing(db: MockDb, nowMs: number, code: string, catalog: CatalogReader, options: Options): Order {
  return advanceOrder(db, nowMs, code, "PROCESSING", undefined, catalog, { actor: options.actor, expectedFrom: options.expectedFrom ?? "CONFIRMED", strict: true });
}

/**
 * PROCESSING to SHIPPED ("Xác nhận bàn giao") with the shipping information staff typed. Carrier and tracking code are required,
 * the estimate must not be in the past, nothing is generated. On-hand stock falls now (reservation converted, one SHIPPED movement per line).
 */
export function confirmHandover(db: MockDb, nowMs: number, code: string, input: ShippingFormInput, catalog: CatalogReader, options: Options): Order {
  const order = findOrder(db, code);
  const expected = options.expectedFrom ?? "PROCESSING";
  if (order.status !== expected) throw staleError(order, "SHIPPED");
  const checked = checkShipping(input, storeDay(nowMs));
  if ("errors" in checked) throw invalid(checked.errors);
  const { carrier, trackingCode, estimatedDelivery, note } = checked.value;
  return advanceOrder(db, nowMs, code, "SHIPPED", { carrier, trackingCode, ...(estimatedDelivery ? { estimatedDelivery } : {}), ...(note ? { note } : {}) }, catalog, { actor: options.actor, expectedFrom: expected, strict: true });
}

/**
 * SHIPPED to COMPLETED ("Giao hàng thành công"). A COD order whose payment is still pending needs `codCollected`: the cash is
 * recorded together with the completion (payment `SUCCEEDED`, an activity line with the actor). Mock Payment orders just complete.
 */
export function completeDelivery(db: MockDb, nowMs: number, code: string, input: CompleteDeliveryInput, catalog: CatalogReader, options: Options): Order {
  const order = findOrder(db, code);
  const expected = options.expectedFrom ?? "SHIPPED";
  if (order.status !== expected) throw staleError(order, "COMPLETED");
  const collects = order.payment.method === "COD" && order.payment.status === "PENDING";
  if (collects && !input.codCollected) throw invalid({ codCollected: "Xác nhận đã thu tiền COD để hoàn thành đơn." });
  advanceOrder(db, nowMs, code, "COMPLETED", undefined, catalog, { actor: options.actor, expectedFrom: expected, strict: true });
  if (collects) {
    const at = new Date(nowMs).toISOString();
    order.payment.status = "SUCCEEDED";
    order.payment.paidAt = at;
    order.updatedAt = at;
    logActivity(order, { kind: "COD_COLLECTED", at, by: options.actor });
  }
  return order;
}

const FIELD_LABEL: Record<"carrier" | "trackingCode" | "estimatedDelivery" | "note", string> = {
  carrier: "Đơn vị vận chuyển",
  trackingCode: "Mã vận đơn",
  estimatedDelivery: "Dự kiến giao",
  note: "Ghi chú",
};
const EMPTY = "(trống)";

function changeLines(before: Order["shipping"], after: CheckedShipping): string[] {
  const shown = (key: keyof typeof FIELD_LABEL, value: string | undefined) => (value ? (key === "estimatedDelivery" ? formatIsoDate(value) : value) : EMPTY);
  const lines: string[] = [];
  for (const key of Object.keys(FIELD_LABEL) as (keyof typeof FIELD_LABEL)[]) {
    const from = before?.[key] || undefined;
    const to = after[key] || undefined;
    if (from !== to) lines.push(`${FIELD_LABEL[key]}: ${shown(key, from)} → ${shown(key, to)}`);
  }
  return lines;
}

/**
 * Edits the shipping information while the order is SHIPPED (changing nothing else). The change is written to the order's
 * activity log with the actor, listing what changed. Saving without any change records nothing. Stale (not SHIPPED anymore) is `ILLEGAL_TRANSITION`.
 */
export function editShipping(db: MockDb, nowMs: number, code: string, input: ShippingFormInput, options: Options): Order {
  const order = findOrder(db, code);
  if (order.status !== "SHIPPED" || (options.expectedFrom && options.expectedFrom !== "SHIPPED")) throw staleError(order, "SHIPPED");
  const checked = checkShipping(input, storeDay(nowMs), order.shipping?.estimatedDelivery);
  if ("errors" in checked) throw invalid(checked.errors);
  const lines = changeLines(order.shipping, checked.value);
  if (lines.length === 0) return order;
  const shipping = { method: order.shipping?.method ?? DEFAULT_SHIPPING_METHOD } as NonNullable<Order["shipping"]>;
  shipping.carrier = checked.value.carrier;
  shipping.trackingCode = checked.value.trackingCode;
  if (checked.value.estimatedDelivery) shipping.estimatedDelivery = checked.value.estimatedDelivery;
  if (checked.value.note) shipping.note = checked.value.note;
  order.shipping = shipping;
  const at = new Date(nowMs).toISOString();
  order.updatedAt = at;
  logActivity(order, { kind: "SHIPPING_EDITED", at, by: options.actor, detail: lines.join("; ") });
  return order;
}
