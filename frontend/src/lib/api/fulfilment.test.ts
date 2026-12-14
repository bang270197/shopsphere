import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { PRODUCTS } from "../mock/catalog-data";
import { shippingDetails } from "@/features/order/orderStateViewModel";
import { trackingViewModel } from "@/features/order/trackingViewModel";
import { orderDetailViewModel } from "@/features/order/orderDetailViewModel";
import type { ShippingFormInput } from "../models/admin";
import type { Order, OrderLineInput, OrderStatus, PaymentMethod } from "../models/order";
import { checkShipping } from "./fulfilmentRules";
import { completeDelivery, confirmHandover, getFulfilmentBoard, startPreparing, updateShippingInfo } from "./fulfilment";
import { listAddresses } from "./identity";
import { listInventory, listStockMovements } from "./inventoryAdmin";
import { readDb, writeDb } from "./mockDb";
import { INVENTORY_CHECK_LATENCY_MS } from "./orderEngine";
import { getOrderAdmin } from "./orderAdmin";
import { getOrder, placeOrder, reportPaymentResult } from "./orders";
import { staffSignOut } from "./staff";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "./testkit";

const LINES: OrderLineInput[] = [{ productId: "p004", quantity: 2 }];
const STAFF = "Phạm Thu Hà";
const ADMIN = "Lê Hoàng Nam";
const FORM: ShippingFormInput = { carrier: "SS Express (mô phỏng)", trackingCode: "SSX-0001", estimatedDelivery: "2026-12-20", note: "Gọi trước khi giao" };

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

async function place(method: PaymentMethod = "COD", lines: OrderLineInput[] = LINES): Promise<Order> {
  const [address] = await listAddresses();
  const order = await placeOrder({ lines, addressId: address.id, paymentMethod: method });
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return getOrder(order.code);
}

/** A confirmed order taken as far as `status` through the fulfilment adapter, signed in as the seeded Staff. */
async function orderAt(status: OrderStatus, method: PaymentMethod = "COD"): Promise<Order> {
  let order = await place(method);
  if (method === "MOCK_PAYMENT") {
    await reportPaymentResult(order.code, "success");
    order = await getOrder(order.code);
  }
  if (status === "CONFIRMED") return order;
  order = await startPreparing(order.code);
  if (status === "PROCESSING") return order;
  order = await confirmHandover(order.code, FORM);
  if (status === "SHIPPED") return order;
  return completeDelivery(order.code, { codCollected: true });
}

const onHand = async (sku: string) => (await listInventory({ q: sku })).items.find((r) => r.sku === sku)!.onHand;
const p004 = PRODUCTS.find((p) => p.id === "p004")!;

describe("permissions", () => {
  it("every function refuses without a staff session (UNAUTHENTICATED), even with a customer signed in", async () => {
    const o = await place();
    for (const call of [() => getFulfilmentBoard(), () => startPreparing(o.code), () => confirmHandover(o.code, FORM), () => completeDelivery(o.code), () => updateShippingInfo(o.code, FORM)]) {
      expect((await failure(call())).code).toBe("UNAUTHENTICATED");
    }
  });

  it("is FORBIDDEN without fulfilment.manage, even for a staff member who may manage orders", async () => {
    const o = await place();
    await signInAsStaff();
    const db = structuredClone(readDb());
    db.staff.find((s) => s.name === STAFF)!.permissions = ["dashboard.view", "orders.view", "orders.manage"];
    writeDb(db);
    for (const call of [() => getFulfilmentBoard(), () => startPreparing(o.code), () => confirmHandover(o.code, FORM), () => completeDelivery(o.code), () => updateShippingInfo(o.code, FORM)]) {
      expect((await failure(call())).code).toBe("FORBIDDEN");
    }
    expect((await getOrder(o.code)).status).toBe("CONFIRMED");
  });

  it("works with fulfilment.manage alone (it does not need orders.view)", async () => {
    await place();
    await signInAsStaff();
    const db = structuredClone(readDb());
    db.staff.find((s) => s.name === STAFF)!.permissions = ["fulfilment.manage"];
    writeDb(db);
    expect((await getFulfilmentBoard()).counts.prepare).toBe(1);
  });

  it("a deactivated account is refused", async () => {
    const o = await place();
    await signInAsStaff();
    const db = structuredClone(readDb());
    db.staff.find((s) => s.name === STAFF)!.active = false;
    writeDb(db);
    expect((await failure(startPreparing(o.code))).code).toBe("ACCOUNT_DISABLED");
    await staffSignOut();
  });
});

describe("the work board", () => {
  it("has four lists by order status, oldest waiting first, with counts; unconfirmed Mock orders are not in it", async () => {
    await signInAsAdmin();
    const first = await place("COD");
    fx.advance(60_000);
    const second = await place("COD");
    const mockUnpaid = await place("MOCK_PAYMENT"); // PENDING_PAYMENT: not confirmed
    const processing = await startPreparing(first.code);
    const board = await getFulfilmentBoard();
    expect(board.lists.prepare.map((i) => i.order.code)).toEqual([second.code]);
    expect(board.lists.processing.map((i) => i.order.code)).toEqual([processing.code]);
    expect(board.counts).toEqual({ prepare: 1, processing: 1, shipping: 0, recent: 0 });
    const everywhere = Object.values(board.lists).flat().map((i) => i.order.code);
    expect(everywhere).not.toContain(mockUnpaid.code);
    expect((await getOrder(mockUnpaid.code)).status).toBe("PENDING_PAYMENT");
  });

  it("an online order enters the queue only once it is paid, and stays separate from its payment status", async () => {
    await signInAsAdmin();
    const o = await place("MOCK_PAYMENT");
    expect((await getFulfilmentBoard()).counts.prepare).toBe(0);
    await reportPaymentResult(o.code, "success");
    const [item] = (await getFulfilmentBoard()).lists.prepare;
    expect(item.order).toMatchObject({ code: o.code, status: "CONFIRMED", payment: { method: "MOCK_PAYMENT", status: "SUCCEEDED" } });
  });

  it("is FIFO on the time each order entered its status", async () => {
    await signInAsAdmin();
    const a = await place();
    fx.advance(5 * 60_000);
    const b = await place();
    fx.advance(5 * 60_000);
    const c = await place();
    expect((await getFulfilmentBoard()).lists.prepare.map((i) => i.order.code)).toEqual([a.code, b.code, c.code]);
  });

  it("lists completed orders for 7 days, newest first", async () => {
    await signInAsAdmin();
    const old = await orderAt("COMPLETED");
    fx.advance(60_000);
    const recent = await orderAt("COMPLETED");
    const age = (code: string, days: number) => {
      const db = structuredClone(readDb());
      const o = db.orders.find((x) => x.code === code)!;
      o.statusHistory = o.statusHistory.map((h) => (h.status === "COMPLETED" ? { ...h, at: new Date(Date.parse(h.at) - days * 86_400_000).toISOString() } : h));
      writeDb(db);
    };
    age(old.code, 3);
    expect((await getFulfilmentBoard()).lists.recent.map((i) => i.order.code)).toEqual([recent.code, old.code]); // newest first
    age(old.code, 5); // now 8 days old
    expect((await getFulfilmentBoard()).lists.recent.map((i) => i.order.code)).toEqual([recent.code]);
  });

  it("leaves out an order whose snapshot was tampered with and counts it", async () => {
    await signInAsAdmin();
    const o = await place();
    const db = structuredClone(readDb());
    db.orders.find((x) => x.code === o.code)!.total += 1;
    writeDb(db);
    const board = await getFulfilmentBoard();
    expect(board.counts.prepare).toBe(0);
    expect(board.unverified).toBe(1);
  });
});

describe("start preparing", () => {
  it("moves CONFIRMED to PROCESSING and records the actor", async () => {
    await signInAsStaff();
    const o = await place();
    const started = await startPreparing(o.code);
    expect(started.status).toBe("PROCESSING");
    expect(started.statusHistory.at(-1)).toMatchObject({ status: "PROCESSING", by: STAFF });
    expect(started.reservation).toBe("HELD");
  });

  it("refuses an order that moved on (ILLEGAL_TRANSITION with the status it is in now) and a repeat", async () => {
    await signInAsStaff();
    const o = await place();
    await startPreparing(o.code);
    const error = await failure(startPreparing(o.code));
    expect(error).toMatchObject({ code: "ILLEGAL_TRANSITION", details: { from: "PROCESSING" } });
    expect((await getOrder(o.code)).statusHistory.filter((h) => h.status === "PROCESSING")).toHaveLength(1);
  });
});

describe("handover", () => {
  it("moves PROCESSING to SHIPPED, stores exactly what staff typed and records the actor", async () => {
    await signInAsStaff();
    const o = await orderAt("PROCESSING");
    const shipped = await confirmHandover(o.code, { carrier: "  Giao nhanh nhà làm  ", trackingCode: " ABC 123 ", estimatedDelivery: "2026-12-25", note: "  để ở bảo vệ " });
    expect(shipped.status).toBe("SHIPPED");
    expect(shipped.shipping).toEqual({ method: "Giao hàng tiêu chuẩn", carrier: "Giao nhanh nhà làm", trackingCode: "ABC 123", estimatedDelivery: "2026-12-25", note: "để ở bảo vệ" });
    expect(shipped.statusHistory.at(-1)).toMatchObject({ status: "SHIPPED", by: STAFF });
  });

  it("decreases the on-hand only now, converts the reservation and writes one SHIPPED movement with the order code", async () => {
    await signInAsStaff();
    const sku = p004.sku;
    const before = await onHand(sku);
    const o = await orderAt("PROCESSING");
    expect(await onHand(sku)).toBe(before); // still on the shelf while preparing
    expect(o.reservation).toBe("HELD");
    const shipped = await confirmHandover(o.code, FORM);
    expect(await onHand(sku)).toBe(before - 2);
    expect(shipped.reservation).toBe("CONVERTED");
    const movements = (await listStockMovements({ sku })).filter((m) => m.reason === "SHIPPED");
    expect(movements).toHaveLength(1);
    expect(movements[0]).toMatchObject({ orderCode: o.code, before, after: before - 2, delta: -2, by: "Hệ thống" });
  });

  it("requires a carrier and a tracking code, writes nothing when refused, and never generates them", async () => {
    await signInAsStaff();
    const o = await orderAt("PROCESSING");
    const sku = p004.sku;
    const before = await onHand(sku);
    for (const bad of [{ ...FORM, trackingCode: "" }, { ...FORM, trackingCode: "   " }, { ...FORM, carrier: "" }, { ...FORM, carrier: "   " }]) {
      const error = await failure(confirmHandover(o.code, bad));
      expect(error.code).toBe("VALIDATION_FAILED");
      expect(Object.keys((error.details as { fields: object }).fields).length).toBeGreaterThan(0);
    }
    const unchanged = await getOrder(o.code);
    expect(unchanged.status).toBe("PROCESSING");
    expect(unchanged.shipping).toEqual({ method: "Giao hàng tiêu chuẩn" });
    expect(await onHand(sku)).toBe(before);
    expect((await listStockMovements({ sku })).filter((m) => m.reason === "SHIPPED")).toHaveLength(0);
  });

  it("refuses an estimate in the past (store day) but accepts today and a later day, and the estimate is optional", async () => {
    await signInAsStaff();
    const o = await orderAt("PROCESSING");
    const error = await failure(confirmHandover(o.code, { ...FORM, estimatedDelivery: "2026-12-11" }));
    expect(error).toMatchObject({ code: "VALIDATION_FAILED", details: { fields: { estimatedDelivery: expect.stringMatching(/quá khứ/) } } });
    expect((await failure(confirmHandover(o.code, { ...FORM, estimatedDelivery: "2026-02-30" }))).code).toBe("VALIDATION_FAILED");
    const shipped = await confirmHandover(o.code, { carrier: "X", trackingCode: "T1", estimatedDelivery: "2026-12-12" }); // today in Vietnam
    expect(shipped.shipping?.estimatedDelivery).toBe("2026-12-12");
    const other = await orderAt("PROCESSING");
    expect((await confirmHandover(other.code, { carrier: "X", trackingCode: "T2" })).shipping).not.toHaveProperty("estimatedDelivery");
  });

  it("rejects over-long values and shows the field messages in Vietnamese", async () => {
    const checked = checkShipping({ carrier: "x".repeat(61), trackingCode: "y".repeat(41), note: "z".repeat(201) }, "2026-12-12");
    expect("errors" in checked && Object.keys(checked.errors).sort()).toEqual(["carrier", "note", "trackingCode"]);
  });

  it("is refused on stale state: not PROCESSING anymore, or already shipped (never ships twice)", async () => {
    await signInAsStaff();
    const o = await orderAt("PROCESSING");
    const sku = p004.sku;
    const before = await onHand(sku);
    await confirmHandover(o.code, FORM);
    expect(await failure(confirmHandover(o.code, FORM))).toMatchObject({ code: "ILLEGAL_TRANSITION", details: { from: "SHIPPED" } });
    expect(await onHand(sku)).toBe(before - 2);
    const confirmed = await place();
    expect(await failure(confirmHandover(confirmed.code, FORM))).toMatchObject({ code: "ILLEGAL_TRANSITION", details: { from: "CONFIRMED" } });
  });

  it("stale refusal wins over a field error", async () => {
    await signInAsStaff();
    const o = await orderAt("SHIPPED");
    expect((await failure(confirmHandover(o.code, { ...FORM, trackingCode: "" }))).code).toBe("ILLEGAL_TRANSITION");
  });
});

describe("completion", () => {
  it("a COD order needs the tick; without it nothing changes", async () => {
    await signInAsStaff();
    const o = await orderAt("SHIPPED", "COD");
    const error = await failure(completeDelivery(o.code, {}));
    expect(error).toMatchObject({ code: "VALIDATION_FAILED", details: { fields: { codCollected: expect.any(String) } } });
    expect((await failure(completeDelivery(o.code, { codCollected: false }))).code).toBe("VALIDATION_FAILED");
    const unchanged = await getOrder(o.code);
    expect(unchanged).toMatchObject({ status: "SHIPPED", payment: { status: "PENDING" } });
    expect(unchanged.payment.paidAt).toBeUndefined();
  });

  it("with the tick the order completes and the payment becomes SUCCEEDED in the same step, logged with the actor", async () => {
    await signInAsStaff();
    const o = await orderAt("SHIPPED", "COD");
    expect(o.payment.status).toBe("PENDING"); // COD stays unpaid until collected, whatever the delivery state
    fx.advance(60_000);
    const done = await completeDelivery(o.code, { codCollected: true });
    expect(done.status).toBe("COMPLETED");
    expect(done.payment).toMatchObject({ status: "SUCCEEDED", method: "COD" });
    expect(done.payment.paidAt).toBe(done.statusHistory.at(-1)!.at);
    expect(done.statusHistory.at(-1)).toMatchObject({ status: "COMPLETED", by: STAFF });
    expect(done.activity).toEqual([{ kind: "COD_COLLECTED", at: done.payment.paidAt, by: STAFF }]);
  });

  it("a Mock Payment order just completes: no tick, payment untouched, no collection logged", async () => {
    await signInAsStaff();
    const o = await orderAt("SHIPPED", "MOCK_PAYMENT");
    const paidAt = o.payment.paidAt;
    const done = await completeDelivery(o.code);
    expect(done.status).toBe("COMPLETED");
    expect(done.payment).toMatchObject({ method: "MOCK_PAYMENT", status: "SUCCEEDED", paidAt });
    expect(done.activity).toBeUndefined();
  });

  it("ticking on a Mock order records no collection", async () => {
    await signInAsStaff();
    const o = await orderAt("SHIPPED", "MOCK_PAYMENT");
    expect((await completeDelivery(o.code, { codCollected: true })).activity).toBeUndefined();
  });

  it("is refused on stale state and cannot be done twice or from PROCESSING", async () => {
    await signInAsStaff();
    const processing = await orderAt("PROCESSING");
    expect(await failure(completeDelivery(processing.code, { codCollected: true }))).toMatchObject({ code: "ILLEGAL_TRANSITION", details: { from: "PROCESSING" } });
    const done = await orderAt("COMPLETED");
    expect(await failure(completeDelivery(done.code, { codCollected: true }))).toMatchObject({ code: "ILLEGAL_TRANSITION", details: { from: "COMPLETED" } });
    expect((await getOrder(done.code)).activity).toHaveLength(1);
  });

  it("does not touch the on-hand again", async () => {
    await signInAsStaff();
    const o = await orderAt("SHIPPED");
    const sku = p004.sku;
    const before = await onHand(sku);
    await completeDelivery(o.code, { codCollected: true });
    expect(await onHand(sku)).toBe(before);
  });
});

describe("editing the shipping information", () => {
  it("is allowed while SHIPPED, changes only the shipping fields and logs what changed with the actor", async () => {
    await signInAsStaff();
    const o = await orderAt("SHIPPED");
    fx.advance(60_000);
    const edited = await updateShippingInfo(o.code, { carrier: "Vận chuyển Nhanh (mô phỏng)", trackingCode: "VCN-77", estimatedDelivery: "2026-12-22", note: "" });
    expect(edited.status).toBe("SHIPPED");
    expect(edited.shipping).toMatchObject({ carrier: "Vận chuyển Nhanh (mô phỏng)", trackingCode: "VCN-77", estimatedDelivery: "2026-12-22" });
    expect(edited.shipping).not.toHaveProperty("note");
    expect(edited.statusHistory).toEqual(o.statusHistory);
    expect(edited.reservation).toBe("CONVERTED");
    expect(edited.activity).toHaveLength(1);
    expect(edited.activity![0]).toMatchObject({ kind: "SHIPPING_EDITED", by: STAFF });
    expect(edited.activity![0].detail).toContain("Mã vận đơn: SSX-0001 → VCN-77");
    expect(edited.activity![0].detail).toContain("Dự kiến giao: 20/12/2026 → 22/12/2026");
    expect(edited.activity![0].detail).toContain("Ghi chú: Gọi trước khi giao → (trống)");
  });

  it("shows the edit in the admin history (merged by time) and the actor, and the status history stays as it was", async () => {
    await signInAsAdmin();
    const o = await orderAt("SHIPPED");
    fx.advance(60_000);
    await updateShippingInfo(o.code, { ...FORM, trackingCode: "NEW-1" });
    const { historyEntries } = await import("@/features/admin/orders/adminOrderViewModel");
    const { order } = await getOrderAdmin(o.code);
    const entries = historyEntries(order);
    expect(entries.at(-1)).toMatchObject({ label: "Sửa thông tin vận chuyển", actor: ADMIN, actorKind: "staff" });
    expect(entries.filter((e) => e.status).map((e) => e.status)).toEqual(order.statusHistory.map((h) => h.status));
  });

  it("validates like the handover, but keeps an estimate that is already stored even after it passed", async () => {
    await signInAsStaff();
    const o = await orderAt("SHIPPED");
    expect((await failure(updateShippingInfo(o.code, { ...FORM, trackingCode: "" }))).code).toBe("VALIDATION_FAILED");
    expect((await failure(updateShippingInfo(o.code, { ...FORM, estimatedDelivery: "2026-12-01" }))).code).toBe("VALIDATION_FAILED");
    const db = structuredClone(readDb()); // the stored estimate has since passed
    db.orders.find((x) => x.code === o.code)!.shipping!.estimatedDelivery = "2026-12-01";
    writeDb(db);
    const edited = await updateShippingInfo(o.code, { ...FORM, trackingCode: "LATE-1", estimatedDelivery: "2026-12-01" });
    expect(edited.shipping).toMatchObject({ trackingCode: "LATE-1", estimatedDelivery: "2026-12-01" });
  });

  it("records nothing when nothing changed", async () => {
    await signInAsStaff();
    const o = await orderAt("SHIPPED");
    const same = await updateShippingInfo(o.code, FORM);
    expect(same.activity).toBeUndefined();
    expect(same.updatedAt).toBe(o.updatedAt);
  });

  it("is refused unless SHIPPED (before handover and after completion)", async () => {
    await signInAsStaff();
    const processing = await orderAt("PROCESSING");
    expect(await failure(updateShippingInfo(processing.code, FORM))).toMatchObject({ code: "ILLEGAL_TRANSITION", details: { from: "PROCESSING" } });
    const done = await orderAt("COMPLETED");
    expect(await failure(updateShippingInfo(done.code, FORM))).toMatchObject({ code: "ILLEGAL_TRANSITION", details: { from: "COMPLETED" } });
  });
});

describe("what the customer sees", () => {
  it("shows exactly what staff typed on the detail and tracking views, and never the staff name or the internal note", async () => {
    await signInAsStaff();
    const o = await orderAt("SHIPPED");
    const typed = { carrier: "Chuyển phát tự đặt", trackingCode: "ZZ 99 abc", estimatedDelivery: "2026-12-30", note: "KHÔNG HIỆN CHO KHÁCH" };
    const edited = await updateShippingInfo(o.code, typed);
    const customerView = await getOrder(edited.code);
    expect(shippingDetails(customerView.shipping)).toEqual({ carrier: "Chuyển phát tự đặt", trackingCode: "ZZ 99 abc", estimatedDelivery: "2026-12-30" });
    const detail = orderDetailViewModel(customerView, fx ? Date.now() : 0, { listHref: "/don-hang" });
    const tracking = trackingViewModel(customerView, Date.now());
    const shown = JSON.stringify([detail, tracking]);
    expect(shown).toContain("Chuyển phát tự đặt");
    expect(shown).toContain("ZZ 99 abc");
    expect(shown).toContain("30/12/2026");
    expect(shown).not.toContain("KHÔNG HIỆN CHO KHÁCH");
    expect(shown).not.toContain(STAFF);
    expect(shown).not.toContain(ADMIN);
  });

  it("a shipped order without handover details (older data) invents nothing", async () => {
    await signInAsStaff();
    const o = await place();
    expect(shippingDetails(o.shipping)).toEqual({});
  });
});
