import { afterEach, beforeEach, describe, expect, it } from "vitest";
import type { AdminOrderQuery, StaffCancelInput } from "../models/admin";
import type { Order, OrderLineInput, OrderStatus, PaymentMethod } from "../models/order";
import { getAvailableUnits } from "./availability";
import { listAddresses } from "./identity";
import { readDb, writeDb } from "./mockDb";
import { HOLD_DURATION_MS, INVENTORY_CHECK_LATENCY_MS } from "./orderEngine";
import { cancelOrderAsStaff, getOrderAdmin, listOrdersAdmin, startOrderProcessing } from "./orderAdmin";
import { advanceOrder, cancelOrder, fastForward, getOrder, placeOrder, reportPaymentResult, switchToCod } from "./orders";
import { PRODUCTS } from "../mock/catalog-data";
import { staffSignOut } from "./staff";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "./testkit";

const BIG: OrderLineInput[] = [{ productId: "p004", quantity: 2 }];
const ADMIN_NAME = "Lê Hoàng Nam";
const STAFF_NAME = "Phạm Thu Hà";

let fx: Fixture;
beforeEach(async () => void (fx = await setup()));
afterEach(teardown);

async function failure(promise: Promise<unknown>) {
  try {
    await promise;
  } catch (error) {
    return error as { code: string; message: string; details?: Record<string, unknown> };
  }
  throw new Error("expected a rejection");
}

async function place(method: PaymentMethod = "COD", lines: OrderLineInput[] = BIG): Promise<Order> {
  const [address] = await listAddresses();
  const order = await placeOrder({ lines, addressId: address.id, paymentMethod: method });
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return getOrder(order.code);
}

async function orderAt(status: OrderStatus): Promise<Order> {
  switch (status) {
    case "PENDING_PAYMENT":
      return place("MOCK_PAYMENT");
    case "CONFIRMED":
      return place("COD");
    case "PROCESSING": {
      const o = await place("COD");
      return advanceOrder(o.code, "PROCESSING");
    }
    case "SHIPPED": {
      const o = await orderAt("PROCESSING");
      return advanceOrder(o.code, "SHIPPED");
    }
    case "COMPLETED": {
      const o = await orderAt("SHIPPED");
      return advanceOrder(o.code, "COMPLETED");
    }
    default:
      throw new Error(`unsupported ${status}`);
  }
}

const cancelInput = (order: Pick<Order, "status">, patch: Partial<StaffCancelInput> = {}): StaffCancelInput => ({ reason: "CUSTOMER_REQUEST", expectedStatus: order.status, ...patch });

/** Staff account that may only read orders (what 0023 will let the Admin configure). */
function restrictStaffToViewing() {
  const db = structuredClone(readDb());
  db.staff.find((s) => s.name === STAFF_NAME)!.permissions = ["dashboard.view", "orders.view"];
  writeDb(db);
}

describe("permissions", () => {
  it("every function refuses without a staff session (UNAUTHENTICATED), even with a customer signed in", async () => {
    const o = await place();
    for (const call of [() => listOrdersAdmin(), () => getOrderAdmin(o.code), () => startOrderProcessing(o.code), () => cancelOrderAsStaff(o.code, cancelInput(o))]) {
      expect((await failure(call())).code).toBe("UNAUTHENTICATED");
    }
  });

  it("a staff account without orders.view is FORBIDDEN on reads and on actions", async () => {
    const o = await place();
    const db = structuredClone(readDb());
    db.staff.find((s) => s.name === STAFF_NAME)!.permissions = ["dashboard.view"];
    writeDb(db);
    await signInAsStaff();
    expect((await failure(listOrdersAdmin())).code).toBe("FORBIDDEN");
    expect((await failure(getOrderAdmin(o.code))).code).toBe("FORBIDDEN");
    expect((await failure(startOrderProcessing(o.code))).code).toBe("FORBIDDEN");
    expect((await failure(cancelOrderAsStaff(o.code, cancelInput(o)))).code).toBe("FORBIDDEN");
  });

  it("orders.view alone reads everything but cannot start or cancel (the order stays untouched)", async () => {
    const o = await place();
    restrictStaffToViewing();
    await signInAsStaff();
    expect((await listOrdersAdmin()).items.map((r) => r.order.code)).toContain(o.code);
    expect((await getOrderAdmin(o.code)).order.status).toBe("CONFIRMED");
    expect((await failure(startOrderProcessing(o.code))).code).toBe("FORBIDDEN");
    expect((await failure(cancelOrderAsStaff(o.code, cancelInput(o)))).code).toBe("FORBIDDEN");
    expect((await getOrder(o.code)).status).toBe("CONFIRMED");
  });

  it("orders.manage implies viewing", async () => {
    await place();
    const db = structuredClone(readDb());
    db.staff.find((s) => s.name === STAFF_NAME)!.permissions = ["orders.manage"];
    writeDb(db);
    await signInAsStaff();
    expect((await listOrdersAdmin()).total).toBe(1);
  });

  it("a signed-out customer cannot reach admin data and a deactivated staff account is refused", async () => {
    await place();
    await signInAsAdmin();
    const db = structuredClone(readDb());
    db.staff.find((s) => s.name === ADMIN_NAME)!.active = false;
    writeDb(db);
    expect((await failure(listOrdersAdmin())).code).toBe("ACCOUNT_DISABLED");
    await staffSignOut();
  });
});

describe("listing every order for staff", () => {
  beforeEach(async () => {
    await teardown();
    fx = await setup({ seeded: true });
    await signInAsAdmin();
  });

  it("returns all 15 seeded orders newest first with the customer's name and phone", async () => {
    const page = await listOrdersAdmin({ limit: 50 });
    expect(page.total).toBe(15);
    expect(page.overall).toBe(15);
    const times = page.items.map((r) => Date.parse(r.order.placedAt));
    expect(times).toEqual([...times].sort((a, b) => b - a));
    expect(page.items[0].customer).toMatchObject({ name: "Nguyễn Minh Anh", phone: "0901234567" });
  });

  it("is not limited to the signed-in customer: another customer's orders are listed too", async () => {
    const before = (await listOrdersAdmin()).total;
    const order = await place();
    expect((await listOrdersAdmin()).total).toBe(before + 1);
    expect((await getOrderAdmin(order.code)).customer.name).toBe("Nguyễn Minh Anh");
  });

  it("filters by every order status and the counts cover all nine", async () => {
    const page = await listOrdersAdmin({ limit: 50 });
    const counts = page.counts.byStatus;
    expect(Object.keys(counts)).toHaveLength(9);
    expect(Object.values(counts).reduce((a, b) => a + b, 0)).toBe(15);
    for (const status of Object.keys(counts) as OrderStatus[]) {
      const filtered = await listOrdersAdmin({ status, limit: 50 });
      expect(filtered.total).toBe(counts[status]);
      expect(filtered.items.every((r) => r.order.status === status)).toBe(true);
    }
  });

  it("filters by payment status (as shown), payment method and date range, combined with AND", async () => {
    const paid = await listOrdersAdmin({ paymentStatus: "SUCCEEDED", limit: 50 });
    expect(paid.total).toBeGreaterThan(0);
    expect(paid.items.every((r) => r.order.payment.status === "SUCCEEDED")).toBe(true);
    const cod = await listOrdersAdmin({ paymentMethod: "COD", limit: 50 });
    expect(cod.items.every((r) => r.order.payment.method === "COD")).toBe(true);
    const both = await listOrdersAdmin({ paymentStatus: "SUCCEEDED", paymentMethod: "COD", status: "COMPLETED", limit: 50 });
    expect(both.items.map((r) => r.order.status)).toEqual(["COMPLETED"]);
    const recent = await listOrdersAdmin({ from: "2026-12-01", to: "2026-12-12", limit: 50 });
    expect(recent.total).toBeLessThan(15);
    expect(recent.items.every((r) => r.order.placedAt >= "2026-11-30T17:00:00.000Z")).toBe(true);
  });

  it("a cancelled order that never took a payment is not matched by 'Chờ thanh toán' (the filter follows what the badge shows)", async () => {
    const pending = await listOrdersAdmin({ paymentStatus: "PENDING", limit: 50 });
    expect(pending.items.every((r) => r.order.status !== "CANCELLED" && r.order.status !== "REJECTED_OUT_OF_STOCK")).toBe(true);
  });

  it("searches by order code (partial, any case, spaces ignored), customer name (without diacritics) and phone (digits only)", async () => {
    const [first] = (await listOrdersAdmin()).items;
    const code = first.order.code;
    expect((await listOrdersAdmin({ q: code.toLowerCase() })).items.map((r) => r.order.code)).toEqual([code]);
    expect((await listOrdersAdmin({ q: ` ${code.slice(0, 6)} ${code.slice(6)} ` })).items.map((r) => r.order.code)).toEqual([code]);
    expect((await listOrdersAdmin({ q: "nguyen minh anh", limit: 50 })).total).toBe(15);
    expect((await listOrdersAdmin({ q: "0901 234 567", limit: 50 })).total).toBe(15);
    expect((await listOrdersAdmin({ q: "0901.234", limit: 50 })).total).toBe(15);
    expect((await listOrdersAdmin({ q: "Trần Văn Không Có" })).total).toBe(0);
    expect((await listOrdersAdmin({ q: "0999999999" })).total).toBe(0);
  });

  it("combines search with filters and pages with offset and limit; counts ignore the status filter but obey the rest", async () => {
    const all = await listOrdersAdmin({ q: "minh anh", limit: 50 });
    const completed = await listOrdersAdmin({ q: "minh anh", status: "COMPLETED", limit: 50 });
    expect(completed.total).toBe(all.counts.byStatus.COMPLETED);
    expect(completed.counts.all).toBe(all.total);
    const pageOne = await listOrdersAdmin({ limit: 5 });
    const pageTwo = await listOrdersAdmin({ offset: 5, limit: 5 });
    expect(pageOne.items).toHaveLength(5);
    expect(pageTwo.items.map((r) => r.order.code)).not.toEqual(pageOne.items.map((r) => r.order.code));
    expect(pageOne.total).toBe(15);
  });

  it("refuses an inverted or malformed date range and bad paging with VALIDATION_FAILED", async () => {
    expect((await failure(listOrdersAdmin({ from: "2026-12-12", to: "2026-12-01" }))).code).toBe("VALIDATION_FAILED");
    expect((await failure(listOrdersAdmin({ from: "12/12/2026" }))).code).toBe("VALIDATION_FAILED");
    expect((await failure(listOrdersAdmin({ limit: 0 }))).code).toBe("VALIDATION_FAILED");
  });

  it("leaves out an order whose snapshot was tampered with and counts it as unverified", async () => {
    const db = structuredClone(readDb());
    db.orders[0].total += 1;
    const code = db.orders[0].code;
    writeDb(db);
    const page = await listOrdersAdmin({ limit: 50 });
    expect(page.unverified).toBe(1);
    expect(page.items.some((r) => r.order.code === code)).toBe(false);
    expect((await failure(getOrderAdmin(code))).code).toBe("SNAPSHOT_TAMPERED");
  });

  it("applies lapsed holds first: an expired Mock order reads as expired", async () => {
    const o = await place("MOCK_PAYMENT");
    fx.advance(HOLD_DURATION_MS);
    const page = await listOrdersAdmin({ q: o.code });
    expect(page.items[0].order.status).toBe("EXPIRED");
  });

  it("getOrderAdmin: ORDER_NOT_FOUND for an unknown code", async () => {
    expect((await failure(getOrderAdmin("SS00000000000"))).code).toBe("ORDER_NOT_FOUND");
  });
});

describe("history records who acted", () => {
  it("system, customer and staff steps carry their actor", async () => {
    const o = await place("MOCK_PAYMENT");
    expect(o.statusHistory.map((h) => h.by)).toEqual(["Khách hàng", "Hệ thống"]);
    await reportPaymentResult(o.code, "success");
    const cod = await place("COD");
    expect(cod.statusHistory.map((h) => h.by)).toEqual(["Khách hàng", "Hệ thống"]);
    await signInAsAdmin();
    const started = await startOrderProcessing(cod.code);
    expect(started.statusHistory.at(-1)).toMatchObject({ status: "PROCESSING", by: ADMIN_NAME });
    expect((await getOrder(o.code)).statusHistory.map((h) => h.by)).toEqual(["Khách hàng", "Hệ thống", "Hệ thống"]);
  });

  it("switching to COD and a customer cancel are the customer's; a lapsed hold is the system's", async () => {
    const a = await place("MOCK_PAYMENT");
    const switched = await switchToCod(a.code);
    expect(switched.statusHistory.at(-1)).toMatchObject({ status: "CONFIRMED", by: "Khách hàng" });
    expect((await cancelOrder(a.code, "Đổi ý")).statusHistory.at(-1)).toMatchObject({ status: "CANCELLED", by: "Khách hàng" });
    const b = await place("MOCK_PAYMENT");
    await fastForward(HOLD_DURATION_MS);
    expect((await getOrder(b.code)).statusHistory.at(-1)).toMatchObject({ status: "EXPIRED", by: "Hệ thống" });
  });
});

describe("Bắt đầu xử lý", () => {
  beforeEach(async () => void (await signInAsAdmin()));

  it("moves CONFIRMED to PROCESSING and records the staff member", async () => {
    const o = await orderAt("CONFIRMED");
    const started = await startOrderProcessing(o.code);
    expect(started.status).toBe("PROCESSING");
    expect(started.statusHistory.at(-1)).toMatchObject({ status: "PROCESSING", by: ADMIN_NAME });
    expect((await getOrderAdmin(o.code)).order.status).toBe("PROCESSING");
  });

  it("works for a paid Mock Payment order too, and a different staff member is recorded under their own name", async () => {
    const o = await place("MOCK_PAYMENT");
    await reportPaymentResult(o.code, "success");
    await staffSignOut();
    await signInAsStaff();
    const started = await startOrderProcessing(o.code);
    expect(started.statusHistory.at(-1)?.by).toBe(STAFF_NAME);
    expect(started.payment.status).toBe("SUCCEEDED");
  });

  it("is refused in every other status with ILLEGAL_TRANSITION (not a no-op), including an order already being processed", async () => {
    for (const status of ["PENDING_PAYMENT", "PROCESSING", "SHIPPED", "COMPLETED"] as const) {
      const o = await orderAt(status);
      const error = await failure(startOrderProcessing(o.code, status));
      expect(error.code, status).toBe("ILLEGAL_TRANSITION");
      expect((await getOrder(o.code)).status).toBe(status);
    }
  });

  it("stale state: the screen showed CONFIRMED but the customer cancelled meanwhile -> refused, details say where it is now", async () => {
    const o = await orderAt("CONFIRMED");
    await cancelOrder(o.code, "Đổi ý");
    const error = await failure(startOrderProcessing(o.code, "CONFIRMED"));
    expect(error.code).toBe("ILLEGAL_TRANSITION");
    expect(error.details).toMatchObject({ from: "CANCELLED", to: "PROCESSING" });
    expect((await getOrder(o.code)).status).toBe("CANCELLED");
  });

  it("stale state: another staff member started it first -> refused, nobody is overwritten", async () => {
    const o = await orderAt("CONFIRMED");
    await startOrderProcessing(o.code);
    const error = await failure(startOrderProcessing(o.code, "CONFIRMED"));
    expect(error.code).toBe("ILLEGAL_TRANSITION");
    expect((await getOrder(o.code)).statusHistory.filter((h) => h.status === "PROCESSING")).toHaveLength(1);
  });
});

describe("staff cancel", () => {
  beforeEach(async () => void (await signInAsAdmin()));

  it("cancels an unpaid COD order: reservation released, stock back, staff recorded, reason stored, no refund", async () => {
    const product = PRODUCTS.find((p) => p.id === "p004")!;
    const before = getAvailableUnits(product);
    const o = await orderAt("CONFIRMED");
    expect(o.reservation).toBe("HELD");
    expect(getAvailableUnits(product)).toBe(before - 2);
    const cancelled = await cancelOrderAsStaff(o.code, { reason: "OUT_OF_STOCK", expectedStatus: "CONFIRMED" });
    expect(cancelled).toMatchObject({ status: "CANCELLED", cancelledBy: "staff", reservation: "RELEASED", cancelReason: "Hết hàng thực tế" });
    expect(cancelled.statusHistory.at(-1)).toMatchObject({ status: "CANCELLED", by: ADMIN_NAME });
    expect(cancelled.refunds).toEqual([]);
    expect(cancelled.payment.status).toBe("PENDING");
    expect(getAvailableUnits(product)).toBe(before);
  });

  it("cancels a Mock order awaiting payment (hold released) and a processing order", async () => {
    const pending = await orderAt("PENDING_PAYMENT");
    const a = await cancelOrderAsStaff(pending.code, cancelInput(pending, { reason: "UNREACHABLE" }));
    expect(a).toMatchObject({ status: "CANCELLED", cancelledBy: "staff", reservation: "RELEASED", cancelReason: "Không liên lạc được" });
    expect(a.expiresAt).toBeUndefined();
    const processing = await orderAt("PROCESSING");
    const b = await cancelOrderAsStaff(processing.code, cancelInput(processing));
    expect(b).toMatchObject({ status: "CANCELLED", reservation: "RELEASED" });
  });

  it("cancels a PAID Mock order: a full simulated refund is recorded, payment becomes REFUNDED, reservation released", async () => {
    const o = await place("MOCK_PAYMENT");
    const paid = await reportPaymentResult(o.code, "success");
    expect(paid).toMatchObject({ status: "CONFIRMED", reservation: "HELD" });
    const cancelled = await cancelOrderAsStaff(o.code, { reason: "CUSTOMER_REQUEST", expectedStatus: "CONFIRMED" });
    expect(cancelled.payment.status).toBe("REFUNDED");
    expect(cancelled.refunds).toHaveLength(1);
    expect(cancelled.refunds[0].amount).toBe(paid.payment.amount);
    expect(cancelled.reservation).toBe("RELEASED");
    expect(cancelled.cancelledBy).toBe("staff");
  });

  it("composes the stored reason from the label and the note; 'Lý do khác' needs a note", async () => {
    const a = await orderAt("CONFIRMED");
    expect((await cancelOrderAsStaff(a.code, cancelInput(a, { reason: "OTHER", note: "  Khách báo sai địa chỉ  " }))).cancelReason).toBe("Lý do khác: Khách báo sai địa chỉ");
    const b = await orderAt("CONFIRMED");
    expect((await cancelOrderAsStaff(b.code, cancelInput(b, { reason: "CUSTOMER_REQUEST", note: "Gọi lúc 9h" }))).cancelReason).toBe("Khách yêu cầu: Gọi lúc 9h");
  });

  it("requires a reason: nothing, an unknown reason, 'Lý do khác' without a note and an over-long note are VALIDATION_FAILED and change nothing", async () => {
    const o = await orderAt("CONFIRMED");
    const bad: Partial<StaffCancelInput>[] = [{ reason: undefined as never }, { reason: "BOGUS" as never }, { reason: "OTHER" }, { reason: "OTHER", note: "   " }, { note: "x".repeat(201) }];
    for (const patch of bad) {
      const error = await failure(cancelOrderAsStaff(o.code, cancelInput(o, patch)));
      expect(error.code, JSON.stringify(patch)).toBe("VALIDATION_FAILED");
      expect(error.details).toHaveProperty("fields");
    }
    expect((await getOrder(o.code)).status).toBe("CONFIRMED");
  });

  it("never after handover and never on a terminal order: SHIPPED, COMPLETED, CANCELLED, EXPIRED", async () => {
    for (const status of ["SHIPPED", "COMPLETED"] as const) {
      const o = await orderAt(status);
      expect((await failure(cancelOrderAsStaff(o.code, cancelInput(o)))).code, status).toBe("ILLEGAL_TRANSITION");
      expect((await getOrder(o.code)).status).toBe(status);
    }
    const c = await orderAt("CONFIRMED");
    await cancelOrderAsStaff(c.code, cancelInput(c));
    expect((await failure(cancelOrderAsStaff(c.code, cancelInput({ status: "CANCELLED" })))).code).toBe("ILLEGAL_TRANSITION");
    const e = await place("MOCK_PAYMENT");
    fx.advance(HOLD_DURATION_MS);
    expect((await failure(cancelOrderAsStaff(e.code, cancelInput({ status: "EXPIRED" })))).code).toBe("ILLEGAL_TRANSITION");
  });

  it("stale state: the customer cancelled meanwhile -> refused, nothing is overwritten (still the customer's cancel)", async () => {
    const o = await orderAt("CONFIRMED");
    await cancelOrder(o.code, "Đổi ý");
    const error = await failure(cancelOrderAsStaff(o.code, { reason: "OTHER", note: "x", expectedStatus: "CONFIRMED" }));
    expect(error.code).toBe("ILLEGAL_TRANSITION");
    expect(error.details).toMatchObject({ from: "CANCELLED" });
    const now = await getOrder(o.code);
    expect(now.cancelledBy).toBe("customer");
    expect(now.cancelReason).toBe("Đổi ý");
  });

  it("stale state: the hold lapsed while the screen showed 'Chờ thanh toán', and a customer payment moved it on -> refused", async () => {
    const lapsed = await place("MOCK_PAYMENT");
    fx.advance(HOLD_DURATION_MS);
    const a = await failure(cancelOrderAsStaff(lapsed.code, { reason: "CUSTOMER_REQUEST", expectedStatus: "PENDING_PAYMENT" }));
    expect(a).toMatchObject({ code: "ILLEGAL_TRANSITION", details: { from: "EXPIRED" } });
    const paying = await place("MOCK_PAYMENT");
    await reportPaymentResult(paying.code, "success");
    const b = await failure(cancelOrderAsStaff(paying.code, { reason: "CUSTOMER_REQUEST", expectedStatus: "PENDING_PAYMENT" }));
    expect(b).toMatchObject({ code: "ILLEGAL_TRANSITION", details: { from: "CONFIRMED" } });
  });

  it("customer-facing cancel still works only for PENDING_PAYMENT and CONFIRMED and is recorded as the customer's", async () => {
    const o = await orderAt("PROCESSING");
    await staffSignOut();
    expect((await failure(cancelOrder(o.code))).code).toBe("ILLEGAL_TRANSITION");
    const c = await orderAt("CONFIRMED");
    expect((await cancelOrder(c.code)).cancelledBy).toBe("customer");
  });
});

describe("what a customer can see of a staff action", () => {
  it("the customer's own order read carries the cancel reason and cancelledBy 'staff', which screens render as 'Cửa hàng' (names are not part of any rendered field)", async () => {
    const o = await orderAt("CONFIRMED");
    await signInAsAdmin();
    await cancelOrderAsStaff(o.code, cancelInput(o, { reason: "OUT_OF_STOCK" }));
    const mine = await getOrder(o.code);
    expect(mine.cancelledBy).toBe("staff");
    expect(mine.cancelReason).toBe("Hết hàng thực tế");
    const query: AdminOrderQuery = { q: o.code };
    expect((await listOrdersAdmin(query)).items[0].order.statusHistory.at(-1)?.by).toBe(ADMIN_NAME);
  });
});
