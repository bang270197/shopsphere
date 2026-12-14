import type { CompleteDeliveryInput, FulfilmentBoard, ShippingFormInput } from "../models/admin";
import type { Order, OrderStatus } from "../models/order";
import { commerceError } from "./commerceErrors";
import { fulfilmentBoard } from "./fulfilmentBoard";
import * as fulfilment from "./fulfilmentEngine";
import type { MockDb } from "./mockDb";
import * as engine from "./orderEngine";
import { getCatalog } from "./runtime";
import { requireStaffCan } from "./staff";
import { load, transact } from "./transaction";

/**
 * Mock back-office adapter for fulfilment (ticket 0022). Every function re-checks `fulfilment.manage` through `requireStaffCan`
 * (the board needs it too: viewing orders on the order screens stays under `orders.view`) and throws a typed error: `FORBIDDEN`,
 * `VALIDATION_FAILED` (details: `ShippingFieldErrors`), `ORDER_NOT_FOUND`, `SNAPSHOT_TAMPERED` and `ILLEGAL_TRANSITION` (details:
 * `IllegalTransitionDetails`, with the status the order is in now). Each step takes the status the screen showed
 * (`expectedStatus`); if the order moved on meanwhile it is refused, never applied twice. The signed-in staff member is recorded
 * in the order history; customer screens never read that name. Carrier, tracking code and dates are only what staff typed.
 */

function verified(db: MockDb, code: string): void {
  const order = engine.findOrder(db, code);
  if (!engine.verifySeal(order)) throw commerceError("SNAPSHOT_TAMPERED", "Không thể xác minh dữ liệu đơn hàng.", { code });
}

/**
 * The work board: confirmed orders waiting to be prepared, orders being prepared, orders handed over and orders completed in the
 * last 7 days, each oldest first. Unconfirmed Mock Payment orders are not on it. Needs `fulfilment.manage`.
 */
export async function getFulfilmentBoard(): Promise<FulfilmentBoard> {
  const { db, nowMs } = load();
  requireStaffCan(db, "fulfilment.manage");
  const ok = db.orders.filter((o) => engine.verifySeal(o));
  const rows = ok.map((order) => {
    const user = db.users.find((u) => u.id === order.userId);
    return { order, customer: { name: user?.name ?? order.shippingAddress.recipient, phone: user?.phone ?? order.shippingAddress.phone, ...(user?.email ? { email: user.email } : {}) } };
  });
  return structuredClone(fulfilmentBoard(rows, nowMs, db.orders.length - ok.length));
}

function step<T>(permissioned: (db: MockDb, nowMs: number, actor: string) => T): T {
  return transact((db, nowMs) => permissioned(db, nowMs, requireStaffCan(db, "fulfilment.manage").name));
}

/** "Bắt đầu chuẩn bị": `CONFIRMED` to `PROCESSING`. */
export async function startPreparing(code: string, expectedStatus: OrderStatus = "CONFIRMED"): Promise<Order> {
  return step((db, nowMs, actor) => {
    verified(db, code);
    return structuredClone(fulfilment.startPreparing(db, nowMs, code, getCatalog(), { actor, expectedFrom: expectedStatus }));
  });
}

/**
 * "Xác nhận bàn giao": `PROCESSING` to `SHIPPED` with the shipping information staff typed (carrier and tracking code required,
 * estimate not in the past). On-hand stock falls now and a `SHIPPED` stock movement carrying the order code is written.
 */
export async function confirmHandover(code: string, input: ShippingFormInput, expectedStatus: OrderStatus = "PROCESSING"): Promise<Order> {
  return step((db, nowMs, actor) => {
    verified(db, code);
    return structuredClone(fulfilment.confirmHandover(db, nowMs, code, input, getCatalog(), { actor, expectedFrom: expectedStatus }));
  });
}

/** "Giao hàng thành công": `SHIPPED` to `COMPLETED`. A COD order with pending payment needs `codCollected`; the payment then becomes `SUCCEEDED`. */
export async function completeDelivery(code: string, input: CompleteDeliveryInput = {}, expectedStatus: OrderStatus = "SHIPPED"): Promise<Order> {
  return step((db, nowMs, actor) => {
    verified(db, code);
    return structuredClone(fulfilment.completeDelivery(db, nowMs, code, input, getCatalog(), { actor, expectedFrom: expectedStatus }));
  });
}

/** "Sửa thông tin vận chuyển": only while `SHIPPED`; what changed is logged with the actor. */
export async function updateShippingInfo(code: string, input: ShippingFormInput, expectedStatus: OrderStatus = "SHIPPED"): Promise<Order> {
  return step((db, nowMs, actor) => {
    verified(db, code);
    return structuredClone(fulfilment.editShipping(db, nowMs, code, input, { actor, expectedFrom: expectedStatus }));
  });
}
