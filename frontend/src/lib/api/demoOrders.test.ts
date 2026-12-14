import { afterEach, describe, expect, it } from "vitest";
import { listOrders, getOrder } from "./index";
import { verifySeal, ORDER_TRANSITIONS } from "./orderEngine";
import { readDb } from "./mockDb";
import { setup, teardown } from "./testkit";
import { ORDER_STATUSES } from "./orderList";
import { onHandUnits } from "./inventory";
import { PRODUCTS } from "../mock/catalog-data";

afterEach(teardown);

describe("demo order history", () => {
  it("is empty by default in tests and present when asked for", async () => {
    await setup();
    expect((await listOrders()).overall).toBe(0);
    teardown();
    await setup({ seeded: true });
    expect((await listOrders()).overall).toBe(15);
  });

  it("spans every order status and every payment status, newest first, all verifiable", async () => {
    await setup({ seeded: true });
    const r = await listOrders({ limit: 50 });
    expect(r.unverified).toBe(0);
    expect(new Set(r.items.map((o) => o.status))).toEqual(new Set(ORDER_STATUSES));
    expect(new Set(r.items.map((o) => o.payment.status))).toEqual(new Set(["PENDING", "SUCCEEDED", "EXPIRED", "REFUNDED", "PARTIALLY_REFUNDED"]));
    const times = r.items.map((o) => Date.parse(o.placedAt));
    expect(times).toEqual([...times].sort((a, b) => b - a));
    expect(new Set(r.items.map((o) => o.code)).size).toBe(r.items.length);
    for (const o of r.items) expect(verifySeal(o)).toBe(true);
  });

  it("each order has a history that follows the legal transitions and never lies in the future", async () => {
    const fx = await setup({ seeded: true });
    void fx;
    const { items } = await listOrders({ limit: 50 });
    for (const o of items) {
      expect(o.statusHistory[0].status).toBe("PENDING_INVENTORY");
      expect(o.statusHistory[o.statusHistory.length - 1].status).toBe(o.status);
      for (let i = 1; i < o.statusHistory.length; i += 1) {
        expect(ORDER_TRANSITIONS[o.statusHistory[i - 1].status], o.code).toContain(o.statusHistory[i].status);
        expect(Date.parse(o.statusHistory[i].at)).toBeGreaterThanOrEqual(Date.parse(o.statusHistory[i - 1].at));
      }
    }
  });

  it("includes shipped orders with and without staff shipping data, multi-line orders and a partial refund", async () => {
    await setup({ seeded: true });
    const { items } = await listOrders({ limit: 50, statuses: ["SHIPPED", "COMPLETED"] });
    const shipped = items.filter((o) => o.status === "SHIPPED");
    expect(shipped.some((o) => o.shipping?.trackingCode)).toBe(true);
    expect(shipped.some((o) => !o.shipping?.carrier && !o.shipping?.trackingCode)).toBe(true);
    expect(items.some((o) => o.lines.length >= 3)).toBe(true);
    const partial = (await listOrders({ paymentStatuses: ["PARTIALLY_REFUNDED"] })).items[0];
    expect(partial.refunds.reduce((s, r) => s + r.amount, 0)).toBeLessThan(partial.total);
  });

  it("seeded orders open through getOrder, do not touch the cart (cartCleared) and keep the catalog sellable", async () => {
    await setup({ seeded: true });
    const { items } = await listOrders({ limit: 50 });
    const accepted = items.filter((o) => ["PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED"].includes(o.status));
    expect(accepted.every((o) => o.cartCleared)).toBe(true);
    expect((await getOrder(items[0].code)).code).toBe(items[0].code);
    const db = readDb();
    for (const p of PRODUCTS.filter((p) => !p.variants)) expect(onHandUnits(db, p)).toBeGreaterThanOrEqual(0);
  });

  it("is seeded once: a second read does not add orders", async () => {
    await setup({ seeded: true });
    await listOrders();
    expect((await listOrders()).overall).toBe(15);
  });
});
