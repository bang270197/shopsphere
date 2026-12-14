import { afterEach, describe, expect, it } from "vitest";
import { ORDER_FIXTURES } from "../mock/order-fixtures";
import type { Order, OrderStatus } from "../models/order";
import { listOrders, placeOrder, listAddresses } from "./index";
import { sealOf } from "./orderEngine";
import { isIsoDate, normalizeCodeQuery, orderListQuery, vnDay } from "./orderList";
import { readDb, writeDb } from "./mockDb";
import { setup, teardown, T0 } from "./testkit";

const base = ORDER_FIXTURES[0].order;
let n = 0;
/** An order placed `daysAgo` days before the fixture clock at the given Vietnam time. */
function make(over: Partial<Order> & { status: OrderStatus }, placedAt: string, code?: string): Order {
  n += 1;
  return { ...base, code: code ?? `SS2026121${String(n).padStart(5, "0")}`, placedAt, ...over, payment: { ...base.payment, ...over.payment } } as Order;
}
const at = (iso: string) => iso;

describe("orderListQuery (pure)", () => {
  const a = make({ status: "COMPLETED" }, at("2026-12-01T03:00:00.000Z"), "SS202612010001");
  const b = make({ status: "CANCELLED", payment: { ...base.payment, status: "PENDING" } }, at("2026-12-05T03:00:00.000Z"), "SS202612050001");
  const c = make({ status: "CONFIRMED", payment: { ...base.payment, status: "SUCCEEDED" } }, at("2026-12-05T08:00:00.000Z"), "SS202612050002");
  const d = make({ status: "EXPIRED", payment: { ...base.payment, status: "EXPIRED" } }, at("2026-12-10T03:00:00.000Z"), "SS202612100001");
  const e = make({ status: "REJECTED_OUT_OF_STOCK" }, at("2026-12-11T03:00:00.000Z"), "SS202612110001");
  const all = [a, d, b, e, c];

  it("sorts newest first", () => {
    expect(orderListQuery(all).items.map((o) => o.code)).toEqual(["SS202612110001", "SS202612100001", "SS202612050002", "SS202612050001", "SS202612010001"]);
  });
  it("breaks ties on the same instant by code, descending", () => {
    const x = make({ status: "COMPLETED" }, "2026-12-02T03:00:00.000Z", "SS202612020001");
    const y = make({ status: "COMPLETED" }, "2026-12-02T03:00:00.000Z", "SS202612020002");
    expect(orderListQuery([x, y]).items.map((o) => o.code)).toEqual(["SS202612020002", "SS202612020001"]);
  });
  it("searches the code: partial, case-insensitive, spaces ignored", () => {
    expect(orderListQuery(all, { q: "050002" }).items.map((o) => o.code)).toEqual(["SS202612050002"]);
    expect(orderListQuery(all, { q: "ss2026 1205" }).total).toBe(2);
    expect(orderListQuery(all, { q: "  ss202612100001 " }).items).toHaveLength(1);
    expect(orderListQuery(all, { q: "zzz" }).total).toBe(0);
    expect(normalizeCodeQuery(" ss 12 ")).toBe("SS12");
  });
  it("filters by order status alone", () => {
    expect(orderListQuery(all, { statuses: ["CANCELLED"] }).items.map((o) => o.code)).toEqual(["SS202612050001"]);
    expect(orderListQuery(all, { statuses: ["CANCELLED", "EXPIRED"] }).total).toBe(2);
  });
  it("filters by payment status as shown: a cancelled order that never paid has none", () => {
    expect(orderListQuery(all, { paymentStatuses: ["SUCCEEDED"] }).items.map((o) => o.code)).toEqual(["SS202612050002"]);
    expect(orderListQuery(all, { paymentStatuses: ["EXPIRED"] }).items.map((o) => o.code)).toEqual(["SS202612100001"]);
    const pending = orderListQuery(all, { paymentStatuses: ["PENDING"] }).items.map((o) => o.code);
    expect(pending).not.toContain("SS202612050001");
    expect(pending).not.toContain("SS202612110001");
    expect(pending).toContain("SS202612010001");
  });
  it("filters by date range in Vietnam days, inclusive, including a same-day range", () => {
    expect(orderListQuery(all, { from: "2026-12-05", to: "2026-12-05" }).total).toBe(2);
    expect(orderListQuery(all, { from: "2026-12-05" }).total).toBe(4);
    expect(orderListQuery(all, { to: "2026-12-04" }).items.map((o) => o.code)).toEqual(["SS202612010001"]);
    // 2026-12-04T18:00Z is already 05/12 01:00 in Vietnam
    const late = make({ status: "COMPLETED" }, "2026-12-04T18:00:00.000Z", "SS202612050009");
    expect(orderListQuery([late], { from: "2026-12-05", to: "2026-12-05" }).total).toBe(1);
    expect(vnDay(late.placedAt)).toBe("2026-12-05");
  });
  it("rejects an inverted or malformed range", () => {
    expect(() => orderListQuery(all, { from: "2026-12-06", to: "2026-12-05" })).toThrowError(/Khoảng ngày không hợp lệ/);
    expect(() => orderListQuery(all, { from: "2026-02-30" })).toThrow();
    expect(isIsoDate("2026-12-31")).toBe(true);
    expect(isIsoDate("2026-1-5")).toBe(false);
  });
  it("combines filters with AND", () => {
    const r = orderListQuery(all, { from: "2026-12-05", to: "2026-12-05", paymentStatuses: ["SUCCEEDED"], statuses: ["CONFIRMED"], q: "05" });
    expect(r.items.map((o) => o.code)).toEqual(["SS202612050002"]);
    expect(orderListQuery(all, { from: "2026-12-05", to: "2026-12-05", statuses: ["COMPLETED"] }).total).toBe(0);
  });
  it("tab counts are 1:1 per status, ignore the status filter, honour the others; the three tab-less statuses count under all", () => {
    const r = orderListQuery(all, { statuses: ["CANCELLED"] });
    expect(r.tabCounts.all).toBe(5);
    expect(r.tabCounts.byStatus.EXPIRED).toBe(1);
    expect(r.tabCounts.byStatus.REJECTED_OUT_OF_STOCK).toBe(1);
    expect(r.tabCounts.byStatus.CANCELLED).toBe(1);
    expect(r.tabCounts.byStatus.SHIPPED).toBe(0);
    expect(Object.values(r.tabCounts.byStatus).reduce((s, v) => s + v, 0)).toBe(r.tabCounts.all);
    const narrowed = orderListQuery(all, { from: "2026-12-05", to: "2026-12-05" });
    expect(narrowed.tabCounts.all).toBe(2);
    expect(narrowed.tabCounts.byStatus.COMPLETED).toBe(0);
  });
  it("pages with offset and limit, total stays the match count, overall the whole list", () => {
    const r = orderListQuery(all, { offset: 1, limit: 2 });
    expect(r.items.map((o) => o.code)).toEqual(["SS202612100001", "SS202612050002"]);
    expect(r.total).toBe(5);
    expect(r.overall).toBe(5);
    expect(orderListQuery(all, { statuses: ["COMPLETED"] }).overall).toBe(5);
    expect(() => orderListQuery(all, { limit: 0 })).toThrow();
  });
});

describe("listOrders (adapter)", () => {
  afterEach(teardown);

  it("requires a session", async () => {
    await setup({ signedIn: false });
    await expect(listOrders()).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
  });

  it("is empty for a customer with no orders", async () => {
    await setup();
    const r = await listOrders();
    expect(r).toMatchObject({ items: [], total: 0, overall: 0, unverified: 0 });
    expect(r.tabCounts.all).toBe(0);
  });

  it("returns only the signed-in customer's orders, newest first, with the stored snapshot", async () => {
    const fx = await setup();
    const [address] = await listAddresses();
    const first = await placeOrder({ lines: [{ productId: "p004", quantity: 2 }], addressId: address.id, paymentMethod: "COD" });
    fx.advance(60_000);
    const second = await placeOrder({ lines: [{ productId: "p009", quantity: 1 }], addressId: address.id, paymentMethod: "MOCK_PAYMENT" });
    const db = structuredClone(readDb());
    const stranger = { ...structuredClone(db.orders[0]), code: "SS202612129999", userId: "someone-else" };
    db.orders.push(stranger);
    writeDb(db);
    const r = await listOrders();
    expect(r.items.map((o) => o.code)).toEqual([second.code, first.code]);
    expect(r.items[1].lines[0]).toMatchObject({ name: expect.any(String), quantity: 2, thumbnail: expect.objectContaining({ alt: expect.any(String) }) });
    expect(r.items.some((o) => o.code === stranger.code)).toBe(false);
  });

  it("applies lazy expiry first: a lapsed hold reads as expired", async () => {
    const fx = await setup();
    const [address] = await listAddresses();
    const o = await placeOrder({ lines: [{ productId: "p004", quantity: 1 }], addressId: address.id, paymentMethod: "MOCK_PAYMENT" });
    fx.at(2000);
    expect((await listOrders()).items[0]).toMatchObject({ code: o.code, status: "PENDING_PAYMENT" });
    fx.at(16 * 60_000);
    const r = await listOrders();
    expect(r.items[0]).toMatchObject({ status: "EXPIRED", payment: expect.objectContaining({ status: "EXPIRED" }) });
    expect(r.tabCounts.byStatus.EXPIRED).toBe(1);
    expect(r.tabCounts.byStatus.PENDING_PAYMENT).toBe(0);
  });

  it("leaves out an order whose snapshot was tampered with and says so", async () => {
    const fx = await setup();
    const [address] = await listAddresses();
    const good = await placeOrder({ lines: [{ productId: "p004", quantity: 1 }], addressId: address.id, paymentMethod: "COD" });
    fx.advance(60_000);
    const bad = await placeOrder({ lines: [{ productId: "p009", quantity: 1 }], addressId: address.id, paymentMethod: "COD" });
    const db = structuredClone(readDb());
    db.orders.find((o) => o.code === bad.code)!.total = 1;
    writeDb(db);
    const r = await listOrders();
    expect(r.items.map((o) => o.code)).toEqual([good.code]);
    expect(r.unverified).toBe(1);
    expect(sealOf(db.orders[0])).toBeTruthy();
  });

  it("rejects an inverted date range", async () => {
    await setup();
    await expect(listOrders({ from: "2026-12-10", to: "2026-12-01" })).rejects.toMatchObject({ code: "VALIDATION_FAILED" });
  });

  it("returns clones: editing a result never changes the stored order", async () => {
    await setup();
    const [address] = await listAddresses();
    await placeOrder({ lines: [{ productId: "p004", quantity: 1 }], addressId: address.id, paymentMethod: "COD" });
    const r = await listOrders();
    r.items[0].total = 5;
    expect((await listOrders()).items[0].total).not.toBe(5);
    expect(T0).toBeGreaterThan(0);
  });
});
