import type { Order, OrderLineInput, OrderStatus, Payment, PaymentMethod, PaymentStatus, Refund, ShippingInfo, StockShortage } from "../models/order";
import { DEMO_ADDRESSES, DEMO_USER } from "../mock/users";
import { snapshotAddress, sealOf, shippedMovement, HOLD_DURATION_MS } from "./orderEngine";
import { onHandUnits, stockKey } from "./inventory";
import type { MockDb } from "./mockDb";
import { DEFAULT_SHIPPING_METHOD, buildQuote } from "./pricing";
import { getCatalog } from "./runtime";

/**
 * Demo order history for the seeded customer (ticket 0013): fifteen deterministic orders spanning every order status and
 * every payment status, dated relative to the adapter clock over the past ~4 months, each with a status history that
 * follows the legal transitions. Mock only: a real backend has real orders. Reservations and shipped units are kept
 * consistent with the statuses, so seeding never changes what the catalog can sell by more than a few units.
 */

const MIN = 60_000;
const HOUR = 60 * MIN;
const DAY = 24 * HOUR;
const VN_OFFSET_MS = 7 * HOUR;

interface SeedSpec {
  /** Age of the order when seeded. */
  ageMs: number;
  method: PaymentMethod;
  status: OrderStatus;
  lines: OrderLineInput[];
  /** Minutes after placement at which each later status was reached (in order). */
  history: [OrderStatus, number][];
  payment?: PaymentStatus;
  /** Minutes after placement the payment was collected. */
  paidAfterMin?: number;
  failedAttemptAfterMin?: number;
  refundAmount?: number;
  shipping?: Partial<ShippingInfo>;
  cancel?: { by: "customer" | "staff"; reason?: string };
  shortages?: { productId: string; requested: number; available: number }[];
  /** For PENDING_INVENTORY: minutes from now until the stock check resolves. */
  checkInMin?: number;
}

const SPECS: SeedSpec[] = [
  { ageMs: 40_000, method: "COD", status: "PENDING_INVENTORY", lines: [{ productId: "p004", quantity: 1 }], history: [], checkInMin: 45 },
  { ageMs: 3 * MIN, method: "MOCK_PAYMENT", status: "PENDING_PAYMENT", lines: [{ productId: "p019", quantity: 1 }, { productId: "p009", quantity: 1 }], history: [["PENDING_PAYMENT", 0]], failedAttemptAfterMin: 1 },
  { ageMs: 1 * DAY + 2 * HOUR, method: "COD", status: "CONFIRMED", lines: [{ productId: "p021", quantity: 2 }, { productId: "p024", quantity: 1 }], history: [["CONFIRMED", 0]] },
  { ageMs: 2 * DAY + 5 * HOUR, method: "MOCK_PAYMENT", status: "CONFIRMED", lines: [{ productId: "p011", quantity: 1 }], history: [["PENDING_PAYMENT", 0], ["CONFIRMED", 4]], payment: "SUCCEEDED", paidAfterMin: 4 },
  { ageMs: 4 * DAY + 3 * HOUR, method: "MOCK_PAYMENT", status: "PROCESSING", lines: [{ productId: "p016", quantity: 1 }, { productId: "p018", quantity: 1 }, { productId: "p019", quantity: 2 }], history: [["PENDING_PAYMENT", 0], ["CONFIRMED", 3], ["PROCESSING", 18 * 60]], payment: "SUCCEEDED", paidAfterMin: 3 },
  { ageMs: 6 * DAY + 1 * HOUR, method: "COD", status: "PROCESSING", lines: [{ productId: "p027", quantity: 3 }], history: [["CONFIRMED", 0], ["PROCESSING", 22 * 60]] },
  { ageMs: 9 * DAY + 6 * HOUR, method: "COD", status: "SHIPPED", lines: [{ productId: "p014", quantity: 1 }, { productId: "p004", quantity: 2 }], history: [["CONFIRMED", 0], ["PROCESSING", 20 * 60], ["SHIPPED", 2 * 24 * 60]], shipping: { carrier: "Giao Hàng Nhanh", trackingCode: "GHN261204118", estimatedDelivery: "2026-12-06" } },
  { ageMs: 12 * DAY + 4 * HOUR, method: "MOCK_PAYMENT", status: "SHIPPED", lines: [{ productId: "p031", quantity: 2 }], history: [["PENDING_PAYMENT", 0], ["CONFIRMED", 5], ["PROCESSING", 15 * 60], ["SHIPPED", 30 * 60]], payment: "SUCCEEDED", paidAfterMin: 5 },
  { ageMs: 20 * DAY + 2 * HOUR, method: "COD", status: "COMPLETED", lines: [{ productId: "p036", quantity: 1 }, { productId: "p038", quantity: 3 }], history: [["CONFIRMED", 0], ["PROCESSING", 16 * 60], ["SHIPPED", 2 * 24 * 60], ["COMPLETED", 4 * 24 * 60]], payment: "SUCCEEDED", paidAfterMin: 4 * 24 * 60, shipping: { carrier: "Viettel Post", trackingCode: "VTP778120934", estimatedDelivery: "2026-11-25" } },
  { ageMs: 35 * DAY + 7 * HOUR, method: "MOCK_PAYMENT", status: "COMPLETED", lines: [{ productId: "p022", quantity: 1 }, { productId: "p008", quantity: 1 }], history: [["PENDING_PAYMENT", 0], ["CONFIRMED", 6], ["PROCESSING", 14 * 60], ["SHIPPED", 2 * 24 * 60], ["COMPLETED", 5 * 24 * 60]], payment: "PARTIALLY_REFUNDED", paidAfterMin: 6, refundAmount: 100_000, shipping: { carrier: "Giao Hàng Tiết Kiệm", trackingCode: "GHTK-S58210447" } },
  { ageMs: 50 * DAY + 3 * HOUR, method: "MOCK_PAYMENT", status: "CANCELLED", lines: [{ productId: "p012", quantity: 1 }], history: [["PENDING_PAYMENT", 0], ["CONFIRMED", 3], ["CANCELLED", 26 * 60]], payment: "REFUNDED", paidAfterMin: 3, cancel: { by: "customer", reason: "Đổi ý, không còn nhu cầu mua" } },
  { ageMs: 70 * DAY + 1 * HOUR, method: "COD", status: "CANCELLED", lines: [{ productId: "p026", quantity: 2 }], history: [["CONFIRMED", 0], ["CANCELLED", 3 * 60]], cancel: { by: "staff", reason: "Không liên lạc được với người nhận" } },
  { ageMs: 85 * DAY + 5 * HOUR, method: "MOCK_PAYMENT", status: "EXPIRED", lines: [{ productId: "p039", quantity: 1 }], history: [["PENDING_PAYMENT", 0], ["EXPIRED", 15]], payment: "EXPIRED" },
  { ageMs: 100 * DAY + 4 * HOUR, method: "COD", status: "REJECTED_OUT_OF_STOCK", lines: [{ productId: "p015", quantity: 3 }, { productId: "p029", quantity: 1 }], history: [["REJECTED_OUT_OF_STOCK", 0]], shortages: [{ productId: "p015", requested: 3, available: 1 }, { productId: "p029", requested: 1, available: 0 }] },
  { ageMs: 118 * DAY + 2 * HOUR, method: "MOCK_PAYMENT", status: "COMPLETED", lines: [{ productId: "p021", quantity: 4 }, { productId: "p023", quantity: 1 }, { productId: "p025", quantity: 2 }], history: [["PENDING_PAYMENT", 0], ["CONFIRMED", 4], ["PROCESSING", 12 * 60], ["SHIPPED", 36 * 60], ["COMPLETED", 4 * 24 * 60]], payment: "SUCCEEDED", paidAfterMin: 4, shipping: { carrier: "Giao Hàng Nhanh", trackingCode: "GHN260821902", estimatedDelivery: "2026-08-20" } },
];

const iso = (ms: number) => new Date(ms).toISOString();

/** Resolves a seed line to a purchasable one: a product with variants takes its first variant. */
function resolveLines(lines: OrderLineInput[]): OrderLineInput[] {
  const catalog = getCatalog();
  return lines.map((line) => {
    const product = catalog.getProduct(line.productId);
    if (!product) throw new Error(`Demo order references a product that is not in the catalog: ${line.productId}`);
    return product.variants?.length ? { ...line, variantSku: product.variants[0].sku } : line;
  });
}

function dayCode(nowMs: number): string {
  const d = new Date(nowMs + VN_OFFSET_MS);
  return `${d.getUTCFullYear()}${String(d.getUTCMonth() + 1).padStart(2, "0")}${String(d.getUTCDate()).padStart(2, "0")}`;
}

/**
 * Appends the demo history to `db` (a draft): orders, reserved/shipped bookkeeping and the order-code sequence. Idempotent
 * through `db.demoSeeded`. Order codes continue each day's sequence, so they never collide with orders placed earlier.
 */
export function seedDemoOrders(db: MockDb, nowMs: number): MockDb {
  if (db.demoSeeded) return db;
  const address = snapshotAddress(DEMO_ADDRESSES[0]);
  // Oldest first so the codes of one day follow the order they were placed in.
  const specs = [...SPECS].sort((a, b) => b.ageMs - a.ageMs);
  for (const spec of specs) {
    const placed = nowMs - spec.ageMs;
    const at = (minutes: number) => iso(placed + minutes * MIN);
    // History is seeded whatever the storefront lists now: without `isListed`, hidden products still price.
    const quote = buildQuote(resolveLines(spec.lines), { getProduct: (id) => getCatalog().getProduct(id) }, placed);
    const day = dayCode(placed);
    const seq = (db.orderSeq[day] ?? 0) + 1;
    db.orderSeq[day] = seq;

    const history = [{ status: "PENDING_INVENTORY" as OrderStatus, at: at(0) }, ...spec.history.map(([status, minutes]) => ({ status, at: at(minutes) }))];
    const paymentStatus: PaymentStatus = spec.payment ?? "PENDING";
    const payment: Payment = { method: spec.method, status: paymentStatus, amount: quote.total, attempts: [] };
    if (spec.failedAttemptAfterMin !== undefined) payment.attempts.push({ at: at(spec.failedAttemptAfterMin), result: "FAILED" });
    if (spec.paidAfterMin !== undefined) {
      payment.paidAt = at(spec.paidAfterMin);
      if (spec.method === "MOCK_PAYMENT") payment.attempts.push({ at: at(spec.paidAfterMin), result: "SUCCEEDED" });
    }
    const refunds: Refund[] = [];
    if (paymentStatus === "REFUNDED") refunds.push({ at: history[history.length - 1].at, amount: quote.total, reason: "Hủy đơn hàng" });
    if (paymentStatus === "PARTIALLY_REFUNDED") refunds.push({ at: at(6 * 24 * 60), amount: spec.refundAmount ?? 0, reason: "Hoàn tiền một phần" });

    const terminalReleased = spec.status === "CANCELLED" || spec.status === "EXPIRED";
    const converted = spec.status === "SHIPPED" || spec.status === "COMPLETED";
    const held = spec.status === "PENDING_PAYMENT" || spec.status === "CONFIRMED" || spec.status === "PROCESSING";
    const shortages: StockShortage[] | undefined = spec.shortages?.map((s) => {
      const line = quote.lines.find((l) => l.productId === s.productId)!;
      return { productId: s.productId, ...(line.variantSku ? { variantSku: line.variantSku } : {}), name: line.name, requested: s.requested, available: s.available };
    });

    const order: Order = {
      code: `SS${day}${String(seq).padStart(4, "0")}`,
      userId: DEMO_USER.id,
      status: spec.status,
      placedAt: at(0),
      updatedAt: history[history.length - 1].at,
      statusHistory: history,
      lines: quote.lines,
      subtotal: quote.subtotal,
      shippingFee: quote.shippingFee,
      discount: quote.discount,
      total: quote.total,
      currency: quote.currency,
      shippingAddress: address,
      seal: "",
      shipping: { method: DEFAULT_SHIPPING_METHOD, ...spec.shipping },
      payment,
      refunds,
      reservation: converted ? "CONVERTED" : held ? "HELD" : terminalReleased ? "RELEASED" : "NONE",
      ...(spec.status === "PENDING_PAYMENT" ? { expiresAt: iso(placed + HOLD_DURATION_MS) } : {}),
      ...(spec.status === "PENDING_INVENTORY" ? { inventoryCheckAt: iso(nowMs + (spec.checkInMin ?? 45) * MIN) } : {}),
      ...(shortages ? { shortages } : {}),
      ...(spec.status === "EXPIRED" ? { expiredReason: "HOLD_LAPSED" as const } : {}),
      ...(spec.cancel ? { cancelledBy: spec.cancel.by, cancelledAt: history[history.length - 1].at, ...(spec.cancel.reason ? { cancelReason: spec.cancel.reason } : {}) } : {}),
      // The seeded lines are not in anyone's cart, so opening one must never touch the cart.
      ...(spec.status !== "PENDING_INVENTORY" && spec.status !== "REJECTED_OUT_OF_STOCK" && spec.status !== "EXPIRED" ? { cartCleared: true } : {}),
    };
    order.seal = sealOf(order);
    if (converted) {
      const shippedAt = history.find((h) => h.status === "SHIPPED")?.at ?? order.updatedAt;
      for (const line of order.lines) {
        const key = stockKey(line.productId, line.variantSku);
        const product = getCatalog().getProduct(line.productId);
        const before = product ? onHandUnits(db, product, line.variantSku) : undefined;
        db.shipped[key] = (db.shipped[key] ?? 0) + line.quantity;
        // The history of a shipped demo order carries its system movement, like an order shipped through the adapter.
        if (before !== undefined) (db.movements ??= []).push(shippedMovement(db, order, line, before, shippedAt));
      }
    }
    db.orders.push(order);
  }
  db.demoSeeded = true;
  return db;
}
