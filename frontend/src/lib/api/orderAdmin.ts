import { STAFF_CANCEL_NOTE_MAX, STAFF_CANCEL_REASON_LABEL } from "../labels/admin";
import type { AdminOrder, AdminOrderCustomer, AdminOrderPage, AdminOrderQuery, StaffCancelFieldErrors, StaffCancelInput } from "../models/admin";
import type { Order, OrderStatus } from "../models/order";
import { adminOrderListQuery } from "./adminOrderList";
import { commerceError } from "./commerceErrors";
import type { MockDb } from "./mockDb";
import * as engine from "./orderEngine";
import { getCatalog } from "./runtime";
import { requireStaffCan } from "./staff";
import { load, transact } from "./transaction";

/**
 * Mock back-office adapter for orders (ticket 0021). Every function re-checks the permission through `requireStaffCan`
 * (`orders.view` to read, `orders.manage` to act) and throws a typed error: `FORBIDDEN`, `VALIDATION_FAILED`
 * (details: `StaffCancelFieldErrors`), `ORDER_NOT_FOUND`, `SNAPSHOT_TAMPERED` and `ILLEGAL_TRANSITION` (details:
 * `IllegalTransitionDetails`: the status the order is in now, so a screen can say what changed). Reads go through `load()`,
 * so due transitions (hold expiry, the stock check) are already applied. Staff actions go through the engine and record
 * the signed-in staff member in the status history; the customer-facing screens never read that name.
 */

function customerOf(db: MockDb, order: Order): AdminOrderCustomer {
  const user = db.users.find((u) => u.id === order.userId);
  return {
    name: user?.name ?? order.shippingAddress.recipient,
    phone: user?.phone ?? order.shippingAddress.phone,
    ...(user?.email ? { email: user.email } : {}),
  };
}

function adminOrder(db: MockDb, order: Order): AdminOrder {
  return { order, customer: customerOf(db, order) };
}

function verified(db: MockDb, code: string): Order {
  const order = engine.findOrder(db, code);
  if (!engine.verifySeal(order)) throw commerceError("SNAPSHOT_TAMPERED", "Không thể xác minh dữ liệu đơn hàng.", { code });
  return order;
}

/**
 * Every order in the shop (not one customer's), newest first, with search, filters, per-status counts and paging. Orders whose
 * stored snapshot fails the seal check are left out and counted in `unverified`. Needs `orders.view`.
 */
export async function listOrdersAdmin(query: AdminOrderQuery = {}): Promise<AdminOrderPage> {
  const { db } = load();
  requireStaffCan(db, "orders.view");
  const ok = db.orders.filter((o) => engine.verifySeal(o));
  const rows = ok.map((o) => adminOrder(db, o));
  return structuredClone(adminOrderListQuery(rows, query, db.orders.length - ok.length));
}

/** One order with its customer, as stored (the price snapshot). Errors: `ORDER_NOT_FOUND`, `SNAPSHOT_TAMPERED`. Needs `orders.view`. */
export async function getOrderAdmin(code: string): Promise<AdminOrder> {
  const { db } = load();
  requireStaffCan(db, "orders.view");
  return structuredClone(adminOrder(db, verified(db, code)));
}

/**
 * "Bắt đầu xử lý": `CONFIRMED` to `PROCESSING`, recorded against the signed-in staff member. `expectedStatus` is the status the
 * screen showed (default `CONFIRMED`): if the order moved on meanwhile the call is refused with `ILLEGAL_TRANSITION`. Needs `orders.manage`.
 */
export async function startOrderProcessing(code: string, expectedStatus: OrderStatus = "CONFIRMED"): Promise<Order> {
  return transact((db, nowMs) => {
    const staff = requireStaffCan(db, "orders.manage");
    verified(db, code);
    return structuredClone(engine.advanceOrder(db, nowMs, code, "PROCESSING", undefined, getCatalog(), { actor: staff.name, expectedFrom: expectedStatus, strict: true }));
  });
}

function checkCancel(input: StaffCancelInput): string {
  const fields: StaffCancelFieldErrors["fields"] = {};
  const note = input.note?.trim() ?? "";
  if (!(input.reason in STAFF_CANCEL_REASON_LABEL)) fields.reason = "Vui lòng chọn lý do hủy đơn.";
  else if (input.reason === "OTHER" && !note) fields.note = "Vui lòng ghi rõ lý do.";
  if (note.length > STAFF_CANCEL_NOTE_MAX) fields.note = `Ghi chú tối đa ${STAFF_CANCEL_NOTE_MAX} ký tự.`;
  if (Object.keys(fields).length > 0) throw commerceError("VALIDATION_FAILED", "Vui lòng kiểm tra lại các trường được đánh dấu.", { fields } satisfies StaffCancelFieldErrors);
  const label = STAFF_CANCEL_REASON_LABEL[input.reason];
  return note ? `${label}: ${note}` : label;
}

/**
 * Staff cancel (`cancelledBy: "staff"`): only in `PENDING_PAYMENT`, `CONFIRMED` and `PROCESSING`, never after handover. A reason is required
 * (`OUT_OF_STOCK`, `CUSTOMER_REQUEST`, `UNREACHABLE`, or `OTHER` with a note). The reservation is released and a succeeded payment is
 * fully refunded (simulated, payment becomes `REFUNDED`). Stale state (`expectedStatus` differs from the current one, or the order is
 * past the cancellable statuses) is refused with `ILLEGAL_TRANSITION`. Needs `orders.manage`.
 */
export async function cancelOrderAsStaff(code: string, input: StaffCancelInput): Promise<Order> {
  return transact((db, nowMs) => {
    const staff = requireStaffCan(db, "orders.manage");
    const reason = checkCancel(input);
    verified(db, code);
    return structuredClone(engine.advanceOrder(db, nowMs, code, "CANCELLED", { reason }, getCatalog(), { actor: staff.name, expectedFrom: input.expectedStatus, strict: true }));
  });
}
