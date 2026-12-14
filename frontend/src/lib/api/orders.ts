import type { AdvanceInput, Order, OrderListQuery, OrderListResult, OrderStatus, PlaceOrderInput, Quote, QuoteInput } from "../models/order";
import { commerceError } from "./commerceErrors";
import * as engine from "./orderEngine";
import { orderListQuery } from "./orderList";
import { buildQuote } from "./pricing";
import { getCatalog } from "./runtime";
import { load, requireUserId, transact } from "./transaction";

/**
 * Mock order adapter: the draft API contract for pricing, ordering and the order lifecycle. The client
 * sends identifiers and intent only; everything priced here comes from the catalog. All operations
 * evaluate due transitions first (lazy expiry) and are idempotent on repeat.
 */

/** Prices a basket entirely from the catalog and validates stock. Never trusts a client price. */
export async function quoteOrder(input: QuoteInput): Promise<Quote> {
  const { db, nowMs } = load();
  const quote = buildQuote(input.lines, getCatalog(), nowMs);
  if (input.addressId !== undefined) {
    const userId = requireUserId(db);
    if (!db.addresses[userId]?.some((a) => a.id === input.addressId)) {
      throw commerceError("INVALID_ADDRESS", "Địa chỉ giao hàng không hợp lệ. Vui lòng chọn lại.", { addressId: input.addressId });
    }
  }
  const shortages = engine.findShortages(db, quote.lines, getCatalog());
  if (shortages.length > 0) throw commerceError("OUT_OF_STOCK", "Một số sản phẩm không đủ hàng.", { lines: shortages });
  return quote;
}

/**
 * Recomputes the price, re-validates stock and stores the order with an immutable snapshot in
 * PENDING_INVENTORY. Errors: UNAUTHENTICATED, OUT_OF_STOCK, PRICE_CHANGED (carries the new quote), INVALID_ADDRESS.
 */
export async function placeOrder(input: PlaceOrderInput): Promise<Order> {
  return transact((db, nowMs) => structuredClone(engine.placeOrder(db, nowMs, requireUserId(db), input, getCatalog())));
}

function ownedOrder(db: ReturnType<typeof load>["db"], code: string): Order {
  const userId = requireUserId(db);
  const order = db.orders.find((o) => o.code === code);
  if (!order || order.userId !== userId) throw commerceError("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.", { code });
  if (!engine.verifySeal(order)) throw commerceError("SNAPSHOT_TAMPERED", "Không thể xác minh dữ liệu đơn hàng.", { code });
  return order;
}

/** The signed-in customer's order as stored (the price snapshot), with due transitions applied. */
export async function getOrder(code: string): Promise<Order> {
  return structuredClone(ownedOrder(load().db, code));
}

/**
 * The signed-in customer's orders, newest first, with search, filters, tab counts and paging computed here (0013).
 * Due transitions are applied first (a lapsed hold reads as expired); only this customer's orders are considered and
 * any whose stored snapshot fails the seal check is left out and counted in `unverified`.
 * Errors: UNAUTHENTICATED, VALIDATION_FAILED (inverted or malformed date range, bad paging).
 */
export async function listOrders(query: OrderListQuery = {}): Promise<OrderListResult> {
  const { db } = load();
  const userId = requireUserId(db);
  const mine = db.orders.filter((o) => o.userId === userId);
  const verified = mine.filter((o) => engine.verifySeal(o));
  return structuredClone(orderListQuery(verified, query, mine.length - verified.length));
}

/**
 * One-time claim to remove the order's lines from the cart: returns the ordered lines the first time the order is
 * seen accepted by the inventory check, and null every time after (or while rejected, expired, cancelled or checking).
 */
export async function claimCartClear(code: string): Promise<Order["lines"] | null> {
  return transact((db) => {
    const order = ownedOrder(db, code);
    return structuredClone(engine.claimCartClear(order));
  });
}

/** Gateway verdict for a Mock Payment order. A success after expiry is logged LATE_IGNORED and changes nothing. */
export async function reportPaymentResult(code: string, result: "success" | "failure"): Promise<Order> {
  return transact((db, nowMs) => structuredClone(engine.reportPaymentResult(db, nowMs, code, result)));
}

/** Customer switches a pending online payment to COD while the hold is open. */
export async function switchToCod(code: string): Promise<Order> {
  return transact((db, nowMs) => {
    ownedOrder(db, code);
    return structuredClone(engine.switchToCod(db, nowMs, code));
  });
}

/** Customer cancel: only in PENDING_PAYMENT and CONFIRMED. A paid order is refunded (simulated). */
export async function cancelOrder(code: string, reason?: string): Promise<Order> {
  return transact((db, nowMs) => {
    ownedOrder(db, code);
    return structuredClone(engine.cancelOrder(db, nowMs, code, reason));
  });
}

/** Staff transition guarded by the state table; carrier, tracking code and estimate are stored only if supplied. */
export async function advanceOrder(code: string, to: OrderStatus, input?: AdvanceInput): Promise<Order> {
  return transact((db, nowMs) => structuredClone(engine.advanceOrder(db, nowMs, code, to, input, getCatalog())));
}

/** Staff records cash collected on delivery. The only way a COD payment becomes SUCCEEDED. */
export async function markCodPaid(code: string): Promise<Order> {
  return transact((db, nowMs) => structuredClone(engine.markCodPaid(db, nowMs, code)));
}

/** Simulated refund of a paid order; PARTIALLY_REFUNDED until the whole amount is returned. */
export async function refundOrder(code: string, amount: number, reason?: string): Promise<Order> {
  return transact((db, nowMs) => structuredClone(engine.refundOrder(db, nowMs, code, amount, reason)));
}

/** Simulation only: moves the adapter's clock forward (the "fast-forward 15 minutes" tool). */
export async function fastForward(ms: number): Promise<void> {
  if (!Number.isFinite(ms) || ms <= 0) throw commerceError("VALIDATION_FAILED", "Khoảng thời gian không hợp lệ.");
  transact((db) => {
    db.clockOffsetMs += Math.trunc(ms);
  });
}
