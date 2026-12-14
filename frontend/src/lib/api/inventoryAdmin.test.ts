import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { PRODUCTS } from "../mock/catalog-data";
import type { ProductInput, StockAdjustmentInput, VariantInput } from "../models/admin";
import type { PaymentMethod } from "../models/order";
import { getAvailableUnits } from "./availability";
import { listAddresses } from "./identity";
import { adjustStock, listInventory, listReservations, listStockMovements } from "./inventoryAdmin";
import { HOLD_DURATION_MS, INVENTORY_CHECK_LATENCY_MS } from "./orderEngine";
import { advanceOrder, cancelOrder, fastForward, placeOrder } from "./orders";
import { createProduct, updateProduct } from "./productAdmin";
import { now } from "./runtime";
import { getDashboardStats, staffSignOut } from "./staff";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "./testkit";

let fx: Fixture;
beforeEach(async () => {
  fx = await setup({ signedIn: false });
  await signInAsAdmin();
});
afterEach(teardown);

async function failure(promise: Promise<unknown>) {
  try {
    await promise;
  } catch (error) {
    return error as { code: string; message: string; status: number; details?: Record<string, unknown> };
  }
  throw new Error("expected a rejection");
}

const input = (patch: Partial<ProductInput> = {}): ProductInput => ({
  name: "Tai nghe Aurora X1",
  brand: "Aurora",
  categoryId: "dien-tu-am-thanh",
  subcategoryId: "tai-nghe",
  sku: "AUR-0001",
  description: "Tai nghe không dây",
  specs: [],
  images: [{ alt: "Tai nghe Aurora X1, ảnh 1" }],
  price: 1_250_000,
  stock: 12,
  ...patch,
});
const variant = (sku: string, options: Record<string, string>, patch: Partial<VariantInput> = {}): VariantInput => ({ sku, options, stock: 5, ...patch });
/** `adjustStock` with the default reason filled in for tests that only care about the quantity. */
const adjust2 = (patch: Partial<StockAdjustmentInput> & Pick<StockAdjustmentInput, "sku">) => adjustStock(adjust(patch));
const fxNow = () => now();
const adjust = (patch: Partial<StockAdjustmentInput> & Pick<StockAdjustmentInput, "sku">): StockAdjustmentInput => ({ mode: "SET", quantity: 1, reason: "STOCKTAKE", ...patch });

async function customerAddress() {
  const { signIn } = await import("./identity");
  const { DEMO_PASSWORD, DEMO_USER } = await import("../mock/users");
  await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
  return (await listAddresses())[0];
}

let keys = 0;
/** A customer order for `quantity` of a product (and variant); returns its code once the inventory check accepted it. */
async function order(productId: string, quantity: number, paymentMethod: PaymentMethod = "COD", variantSku?: string) {
  const address = await customerAddress();
  const placed = await placeOrder({ lines: [{ productId, quantity, ...(variantSku ? { variantSku } : {}) }], addressId: address.id, paymentMethod, idempotencyKey: `k-inv-${(keys += 1)}` });
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return placed.code;
}

const rowOf = async (sku: string) => (await listInventory({ q: sku, limit: 100 })).items.find((r) => r.sku === sku)!;

describe("the SKU list: on-hand, reserved, available", () => {
  it("lists a product's own SKU and every active variant, with available = on-hand when nothing is held", async () => {
    const plain = await createProduct(input());
    await createProduct(input({ name: "Loa Aurora", sku: "AUR-0002", stock: undefined, variants: [variant("AUR-0002-DEN", { "Màu sắc": "Đen" }, { stock: 7 }), variant("AUR-0002-BAC", { "Màu sắc": "Bạc" }, { stock: 3 })] }));
    expect(await rowOf("AUR-0001")).toMatchObject({ productId: plain.id, onHand: 12, reserved: 0, available: 12, status: "IN_STOCK", holds: { orders: 0, units: 0 }, options: {} });
    expect(await rowOf("AUR-0002-DEN")).toMatchObject({ onHand: 7, reserved: 0, available: 7, options: { "Màu sắc": "Đen" }, variantSku: "AUR-0002-DEN", status: "IN_STOCK" });
    expect(await rowOf("AUR-0002-BAC")).toMatchObject({ onHand: 3, available: 3, status: "LOW_STOCK" });
    expect((await listInventory({ q: "AUR-0002", limit: 100 })).items.some((r) => r.sku === "AUR-0002")).toBe(false);
  });

  it("subtracts the units of active holds: available = on-hand - reserved, and on-hand stays until the order ships", async () => {
    const made = await createProduct(input());
    await order(made.id, 3);
    await order(made.id, 2, "MOCK_PAYMENT");
    expect(await rowOf("AUR-0001")).toMatchObject({ onHand: 12, reserved: 5, available: 7, holds: { orders: 2, units: 5 } });
    expect(getAvailableUnits((await import("./catalogStore")).getCatalogView().productById.get(made.id)!)).toBe(7);
  });

  it("releases a Mock Payment hold when it lapses, by the injected clock", async () => {
    const made = await createProduct(input());
    await order(made.id, 4, "MOCK_PAYMENT");
    expect((await rowOf("AUR-0001")).reserved).toBe(4);
    const [hold] = await listReservations({ sku: "AUR-0001" });
    expect(hold).toMatchObject({ quantity: 4, paymentMethod: "MOCK_PAYMENT", paid: false });
    expect(Date.parse(hold.expiresAt!) - Date.parse(hold.since)).toBe(HOLD_DURATION_MS - INVENTORY_CHECK_LATENCY_MS);
    fx.advance(HOLD_DURATION_MS);
    expect(await rowOf("AUR-0001")).toMatchObject({ reserved: 0, available: 12, holds: { orders: 0, units: 0 } });
    expect(await listReservations({ sku: "AUR-0001" })).toEqual([]);
  });

  it("also releases it when the simulation fast-forwards the clock, and when the order is cancelled", async () => {
    const made = await createProduct(input());
    await order(made.id, 2, "MOCK_PAYMENT");
    await fastForward(HOLD_DURATION_MS);
    expect((await rowOf("AUR-0001")).available).toBe(12);
    const code = await order(made.id, 5);
    expect((await rowOf("AUR-0001")).available).toBe(7);
    await cancelOrder(code);
    expect((await rowOf("AUR-0001")).available).toBe(12);
  });

  it("filters by status, text, category and sorts; the summary always covers every active SKU", async () => {
    await createProduct(input({ sku: "AUR-LOW", name: "Cáp Aurora", stock: 2 }));
    await createProduct(input({ sku: "AUR-OUT", name: "Sạc Aurora", stock: 0 }));
    const all = await listInventory({ limit: 500 });
    const low = await listInventory({ status: "LOW_STOCK", limit: 500 });
    const out = await listInventory({ status: "OUT_OF_STOCK", limit: 500 });
    expect(low.items.every((r) => r.status === "LOW_STOCK")).toBe(true);
    expect(out.items.map((r) => r.sku)).toContain("AUR-OUT");
    expect(low.total).toBe(all.summary.low);
    expect(out.total).toBe(all.summary.out);
    expect(low.summary).toEqual(all.summary);
    expect(all.summary.low + all.summary.out + all.summary.ok).toBe(all.summary.skus);
    expect(all.total).toBe(all.summary.skus);
    expect((await listInventory({ q: "sac aurora" })).items.map((r) => r.sku)).toEqual(["AUR-OUT"]);
    const byAvailable = (await listInventory({ q: "aurora", sort: "available-asc" })).items.map((r) => r.available);
    expect(byAvailable).toEqual([...byAvailable].sort((a, b) => a - b));
    expect((await listInventory({ categoryId: "dien-tu-am-thanh", subcategoryId: "tai-nghe", limit: 500 })).items.every((r) => r.categoryId === "dien-tu-am-thanh")).toBe(true);
    expect((await listInventory({ offset: 5, limit: 3 })).items).toHaveLength(3);
  });

  it("counts active SKUs only: a deactivated variant leaves the list and the summary, and the dashboard agrees", async () => {
    const made = await createProduct(input({ stock: undefined, variants: [variant("AUR-0001-DEN", { "Màu sắc": "Đen" }, { stock: 2 }), variant("AUR-0001-BAC", { "Màu sắc": "Bạc" }, { stock: 0 })] }));
    const before = await listInventory({ limit: 500 });
    expect(before.items.filter((r) => r.productId === made.id)).toHaveLength(2);
    await updateProduct(made.id, input({ stock: undefined, variants: [variant("AUR-0001-DEN", { "Màu sắc": "Đen" }), variant("AUR-0001-BAC", { "Màu sắc": "Bạc" }, { active: false })] }));
    const after = await listInventory({ limit: 500 });
    expect(after.items.filter((r) => r.productId === made.id).map((r) => r.sku)).toEqual(["AUR-0001-DEN"]);
    expect(after.summary.out).toBe(before.summary.out - 1);
    const dash = await getDashboardStats();
    expect({ low: dash.lowStockSkus, out: dash.outOfStockSkus }).toEqual({ low: after.summary.low, out: after.summary.out });
  });

  it("matches the dashboard's low and out figures exactly, over the demo history too", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsAdmin();
    const page = await listInventory({ limit: 500 });
    const dash = await getDashboardStats();
    expect(page.summary.low).toBe(dash.lowStockSkus);
    expect(page.summary.out).toBe(dash.outOfStockSkus);
    expect(page.summary.skus).toBe(PRODUCTS.reduce((n, p) => n + (p.variants?.length || 1), 0));
  });
});

describe("holds", () => {
  it("lists each active hold with its order, quantity, type, since, expiry and customer; a SKU's reserved equals the sum of its holds", async () => {
    const made = await createProduct(input());
    const cod = await order(made.id, 3);
    const online = await order(made.id, 2, "MOCK_PAYMENT");
    const holds = await listReservations({ sku: "AUR-0001" });
    expect(holds.map((h) => h.orderCode).sort()).toEqual([cod, online].sort());
    expect(holds[0]).toMatchObject({ orderCode: online, paymentMethod: "MOCK_PAYMENT", paid: false, customerName: expect.any(String) });
    expect(holds[0].expiresAt).toBeDefined();
    expect(holds[1]).toMatchObject({ orderCode: cod, paymentMethod: "COD", paid: false });
    expect(holds[1].expiresAt).toBeUndefined();
    expect(holds.reduce((n, h) => n + h.quantity, 0)).toBe((await rowOf("AUR-0001")).reserved);
  });

  it("reconciles for every SKU over the whole demo history: reserved = sum of listed holds, no hold without units", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsAdmin();
    const rows = (await listInventory({ limit: 500 })).items;
    const holds = await listReservations();
    expect(holds.length).toBeGreaterThan(0);
    for (const row of rows) {
      const sum = holds.filter((h) => h.sku === row.sku).reduce((n, h) => n + h.quantity, 0);
      expect(sum, row.sku).toBe(row.reserved);
    }
    expect(holds.reduce((n, h) => n + h.quantity, 0)).toBe(rows.reduce((n, r) => n + r.reserved, 0));
  });

  it("drops a paid online order's expiry: it is held until it ships or is cancelled", async () => {
    const made = await createProduct(input());
    const code = await order(made.id, 1, "MOCK_PAYMENT");
    const { reportPaymentResult } = await import("./orders");
    await reportPaymentResult(code, "success");
    const [hold] = await listReservations({ sku: "AUR-0001" });
    expect(hold).toMatchObject({ orderCode: code, paymentMethod: "MOCK_PAYMENT", paid: true });
    expect(hold.expiresAt).toBeUndefined();
  });
});

describe("adjusting stock", () => {
  it("sets the on-hand to N (stock-take) and records the movement with before, after, delta, reason, note and who", async () => {
    await createProduct(input());
    const { row, movement } = await adjust2({ sku: "AUR-0001", mode: "SET", quantity: 20, reason: "STOCKTAKE", note: "  Kiểm kê cuối tháng " });
    expect(row).toMatchObject({ onHand: 20, available: 20 });
    expect(movement).toMatchObject({ sku: "AUR-0001", before: 12, after: 20, delta: 8, reason: "STOCKTAKE", note: "Kiểm kê cuối tháng", by: "Lê Hoàng Nam" });
    expect(movement.at).toBe(new Date(fxNow()).toISOString());
    expect(movement.orderCode).toBeUndefined();
  });

  it("adds and removes units (the delta mode)", async () => {
    await createProduct(input());
    expect((await adjust2({ sku: "AUR-0001", mode: "DELTA", quantity: 5, reason: "RESTOCK" })).row.onHand).toBe(17);
    const removed = await adjust2({ sku: "AUR-0001", mode: "DELTA", quantity: -4, reason: "DAMAGE" });
    expect(removed.row.onHand).toBe(13);
    expect(removed.movement).toMatchObject({ before: 17, after: 13, delta: -4, reason: "DAMAGE" });
    expect(removed.movement.note).toBeUndefined();
  });

  it("refuses to go below the units held (BELOW_RESERVED, with the stated message) in either mode, and changes nothing", async () => {
    const made = await createProduct(input());
    await order(made.id, 4);
    const set = await failure(adjustStock(adjust({ sku: "AUR-0001", mode: "SET", quantity: 3 })));
    expect(set).toMatchObject({ code: "BELOW_RESERVED", status: 409, message: "Không thể giảm dưới số lượng đang giữ chỗ (4)", details: { reserved: 4, onHand: 12, requested: 3 } });
    expect(await failure(adjustStock(adjust({ sku: "AUR-0001", mode: "DELTA", quantity: -9 })))).toMatchObject({ code: "BELOW_RESERVED", details: { requested: 3 } });
    expect(await failure(adjustStock(adjust({ sku: "AUR-0001", mode: "DELTA", quantity: -50 })))).toMatchObject({ code: "BELOW_RESERVED" });
    expect((await rowOf("AUR-0001")).onHand).toBe(12);
    expect(await listStockMovements({ sku: "AUR-0001" })).toHaveLength(1);
    // Exactly the reserved units is allowed.
    expect((await adjustStock(adjust({ sku: "AUR-0001", mode: "SET", quantity: 4 }))).row).toMatchObject({ onHand: 4, reserved: 4, available: 0, status: "OUT_OF_STOCK" });
    expect((await adjustStock(adjust({ sku: "AUR-0001", mode: "DELTA", quantity: 1 }))).row.onHand).toBe(5);
  });

  it("lets the units go once the hold lapsed (lazy expiry decides, not a stale figure)", async () => {
    const made = await createProduct(input());
    await order(made.id, 4, "MOCK_PAYMENT");
    expect(await failure(adjustStock(adjust({ sku: "AUR-0001", quantity: 2 })))).toMatchObject({ code: "BELOW_RESERVED" });
    fx.advance(HOLD_DURATION_MS);
    expect((await adjustStock(adjust({ sku: "AUR-0001", quantity: 2 }))).row).toMatchObject({ onHand: 2, reserved: 0, available: 2 });
  });

  it("validates per field in Vietnamese: whole numbers, never negative, a reason is required, the note is short", async () => {
    await createProduct(input());
    const sku = "AUR-0001";
    expect(await failure(adjustStock(adjust({ sku, quantity: 2.5 })))).toMatchObject({ code: "VALIDATION_FAILED", status: 422, details: { fields: { quantity: "Nhập số nguyên, không có phần thập phân." } } });
    expect(await failure(adjustStock(adjust({ sku, quantity: -1 })))).toMatchObject({ details: { fields: { quantity: "Số lượng thực tế không được âm." } } });
    expect(await failure(adjustStock(adjust({ sku, quantity: Number.NaN })))).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(await failure(adjustStock(adjust({ sku, mode: "DELTA", quantity: 0 })))).toMatchObject({ details: { fields: { quantity: "Nhập số lượng khác 0." } } });
    expect(await failure(adjustStock(adjust({ sku, mode: "DELTA", quantity: -13 })))).toMatchObject({ details: { fields: { quantity: "Không thể xuất quá số đang có trong kho (12)." } } });
    expect(await failure(adjustStock(adjust({ sku, quantity: 12 })))).toMatchObject({ details: { fields: { quantity: "Số lượng thực tế không thay đổi." } } });
    expect(await failure(adjustStock(adjust({ sku, quantity: 2_000_000 })))).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(await failure(adjustStock({ ...adjust({ sku, quantity: 5 }), reason: undefined as never }))).toMatchObject({ details: { fields: { reason: "Chọn lý do điều chỉnh." } } });
    expect(await failure(adjustStock({ ...adjust({ sku, quantity: 5 }), reason: "INITIAL" as never }))).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(await failure(adjustStock({ ...adjust({ sku, quantity: 5 }), reason: "SHIPPED" as never }))).toMatchObject({ code: "VALIDATION_FAILED" });
    expect(await failure(adjustStock(adjust({ sku, quantity: 5, note: "x".repeat(201) })))).toMatchObject({ details: { fields: { note: "Ghi chú tối đa 200 ký tự." } } });
    expect(await failure(adjustStock(adjust({ sku: "KHONG-CO", quantity: 5 })))).toMatchObject({ code: "VALIDATION_FAILED", details: { fields: { sku: expect.stringContaining("Không tìm thấy") } } });
    expect(await listStockMovements({ sku })).toHaveLength(1);
  });

  it("adjusts one variant without touching its siblings, and a deactivated variant is not found", async () => {
    const made = await createProduct(input({ stock: undefined, variants: [variant("AUR-0001-DEN", { "Màu sắc": "Đen" }, { stock: 7 }), variant("AUR-0001-BAC", { "Màu sắc": "Bạc" }, { stock: 3 })] }));
    const result = await adjustStock(adjust({ sku: "AUR-0001-BAC", mode: "DELTA", quantity: 10, reason: "RESTOCK" }));
    expect(result.row).toMatchObject({ onHand: 13, variantSku: "AUR-0001-BAC" });
    expect(result.movement).toMatchObject({ sku: "AUR-0001-BAC", variantSku: "AUR-0001-BAC", productId: made.id, before: 3, after: 13 });
    expect((await rowOf("AUR-0001-DEN")).onHand).toBe(7);
    expect(getAvailableUnits((await import("./catalogStore")).getCatalogView().productById.get(made.id)!)).toBe(20);
    await updateProduct(made.id, input({ stock: undefined, variants: [variant("AUR-0001-DEN", { "Màu sắc": "Đen" }), variant("AUR-0001-BAC", { "Màu sắc": "Bạc" }, { active: false })] }));
    expect(await failure(adjustStock(adjust({ sku: "AUR-0001-BAC", quantity: 1 })))).toMatchObject({ code: "VALIDATION_FAILED" });
  });

  it("adjusts a seed product the storefront already sells, and the storefront follows", async () => {
    const seed = PRODUCTS.find((p) => !p.variants?.length && p.stock > 10)!;
    expect((await rowOf(seed.sku)).onHand).toBe(seed.stock);
    await adjustStock(adjust({ sku: seed.sku, mode: "DELTA", quantity: -seed.stock + 3, reason: "DAMAGE" }));
    expect(await rowOf(seed.sku)).toMatchObject({ onHand: 3, available: 3, status: "LOW_STOCK" });
    const { getCatalogView } = await import("./catalogStore");
    expect(getAvailableUnits(getCatalogView().productById.get(seed.id)!)).toBe(3);
    const dash = await getDashboardStats();
    expect(dash.lowStockSkus).toBe((await listInventory({ limit: 500 })).summary.low);
  });

  it("keeps the shipped units apart: adjusting after a shipment sets the on-hand to exactly N", async () => {
    const made = await createProduct(input());
    const code = await order(made.id, 5);
    await advanceOrder(code, "PROCESSING");
    await advanceOrder(code, "SHIPPED");
    expect(await rowOf("AUR-0001")).toMatchObject({ onHand: 7, reserved: 0 });
    await adjustStock(adjust({ sku: "AUR-0001", mode: "SET", quantity: 40, reason: "RESTOCK" }));
    expect(await rowOf("AUR-0001")).toMatchObject({ onHand: 40, available: 40 });
    await adjustStock(adjust({ sku: "AUR-0001", mode: "DELTA", quantity: -1, reason: "OTHER" }));
    expect((await rowOf("AUR-0001")).onHand).toBe(39);
  });
});

describe("movement history", () => {
  it("shows Khởi tạo, adjustments and the SHIPPED decrease with the order code, newest first, and is read-only", async () => {
    const made = await createProduct(input());
    fx.advance(60_000);
    await adjustStock(adjust({ sku: "AUR-0001", mode: "SET", quantity: 20, reason: "RESTOCK", note: "Nhập lô mới" }));
    fx.advance(60_000);
    const code = await order(made.id, 6);
    await advanceOrder(code, "PROCESSING");
    fx.advance(60_000);
    await advanceOrder(code, "SHIPPED", { carrier: "GHN" });
    const history = await listStockMovements({ sku: "AUR-0001" });
    expect(history.map((m) => m.reason)).toEqual(["SHIPPED", "RESTOCK", "INITIAL"]);
    expect(history[0]).toMatchObject({ orderCode: code, before: 20, after: 14, delta: -6, by: "Hệ thống", productId: made.id });
    expect(history[1]).toMatchObject({ before: 12, after: 20, delta: 8, note: "Nhập lô mới", by: "Lê Hoàng Nam" });
    expect(history[2]).toMatchObject({ before: 0, after: 12, delta: 12 });
    expect((await rowOf("AUR-0001")).onHand).toBe(14);
    // Reading hands back copies: changing one does not change the history.
    history[0].delta = 999;
    expect((await listStockMovements({ sku: "AUR-0001" }))[0].delta).toBe(-6);
  });

  it("writes one SHIPPED movement per line (variants included) and only once", async () => {
    const made = await createProduct(input({ stock: undefined, variants: [variant("AUR-0001-DEN", { "Màu sắc": "Đen" }, { stock: 9 })] }));
    const code = await order(made.id, 2, "COD", "AUR-0001-DEN");
    await advanceOrder(code, "PROCESSING");
    await advanceOrder(code, "SHIPPED");
    await advanceOrder(code, "SHIPPED");
    await advanceOrder(code, "COMPLETED");
    const shipped = (await listStockMovements({ sku: "AUR-0001-DEN" })).filter((m) => m.reason === "SHIPPED");
    expect(shipped).toHaveLength(1);
    expect(shipped[0]).toMatchObject({ sku: "AUR-0001-DEN", variantSku: "AUR-0001-DEN", before: 9, after: 7, delta: -2, orderCode: code });
  });

  it("writes none for an order that never ships (cancelled, expired), and none for a rejected one", async () => {
    const made = await createProduct(input());
    const cancelled = await order(made.id, 2);
    await cancelOrder(cancelled);
    await order(made.id, 1, "MOCK_PAYMENT");
    fx.advance(HOLD_DURATION_MS);
    expect((await listStockMovements({ sku: "AUR-0001" })).map((m) => m.reason)).toEqual(["INITIAL"]);
  });

  it("gives the demo history's shipped orders their SHIPPED movement, consistent with the on-hand", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsAdmin();
    const sku = PRODUCTS.find((p) => p.id === "p014")!;
    const target = sku.variants?.[0]?.sku ?? sku.sku;
    const [shipped] = await listStockMovements({ sku: target });
    expect(shipped).toMatchObject({ reason: "SHIPPED", by: "Hệ thống", orderCode: expect.stringMatching(/^SS\d{12}$/) });
    expect((await rowOf(target)).onHand).toBe(shipped.after);
  });
});

describe("permissions", () => {
  it("lets Staff read but refuses every write with FORBIDDEN, changing nothing", async () => {
    await createProduct(input());
    await staffSignOut();
    await signInAsStaff();
    expect((await listInventory({ limit: 500 })).total).toBeGreaterThan(40);
    expect(await listReservations()).toEqual([]);
    expect(await listStockMovements({ sku: "AUR-0001" })).toHaveLength(1);
    const refused = await failure(adjustStock(adjust({ sku: "AUR-0001", quantity: 99 })));
    expect(refused).toMatchObject({ code: "FORBIDDEN", status: 403, details: { permission: "inventory.adjust" } });
    expect((await rowOf("AUR-0001")).onHand).toBe(12);
    expect(await listStockMovements({ sku: "AUR-0001" })).toHaveLength(1);
  });

  it("needs a staff session: signed out is UNAUTHENTICATED for every function", async () => {
    await staffSignOut();
    expect(await failure(listInventory())).toMatchObject({ code: "UNAUTHENTICATED" });
    expect(await failure(listReservations())).toMatchObject({ code: "UNAUTHENTICATED" });
    expect(await failure(listStockMovements({ sku: "X" }))).toMatchObject({ code: "UNAUTHENTICATED" });
    expect(await failure(adjustStock(adjust({ sku: "X" })))).toMatchObject({ code: "UNAUTHENTICATED" });
  });
});
