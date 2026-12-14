import type { StockMovement } from "../models/admin";
import type { Product } from "../models/catalog";
import type { Address } from "../models/identity";
import {
  CURRENCY,
  type AdvanceInput,
  type Order,
  type OrderLine,
  type OrderStatus,
  type PaymentMethod,
  type PlaceOrderInput,
  type Quote,
  type Refund,
  type ShippingAddressSnapshot,
  type StockShortage,
} from "../models/order";
import { commerceError } from "./commerceErrors";
import { availableUnitsIn, onHandUnits, stockKey } from "./inventory";
import type { MockDb } from "./mockDb";
import { DEFAULT_SHIPPING_METHOD, buildQuote, fingerprint } from "./pricing";
import type { CatalogReader } from "./runtime";

/**
 * The order lifecycle as pure functions. `settle(db, nowMs)` evaluates every due transition (the
 * asynchronous inventory check, hold expiry) and every operation settles first, so a read is always
 * current. Operations change a draft `MockDb` they are given (the adapter clones before calling).
 */

/** Simulated latency of the asynchronous inventory check. */
export const INVENTORY_CHECK_LATENCY_MS = 1500;
/** Mock Payment hold: fixed from creation, never extended. */
export const HOLD_DURATION_MS = 15 * 60 * 1000;

export const PAYMENT_METHODS: readonly PaymentMethod[] = ["COD", "MOCK_PAYMENT"];

/** Every legal order transition, whoever performs it. */
export const ORDER_TRANSITIONS: Record<OrderStatus, readonly OrderStatus[]> = {
  PENDING_INVENTORY: ["PENDING_PAYMENT", "CONFIRMED", "REJECTED_OUT_OF_STOCK"],
  PENDING_PAYMENT: ["CONFIRMED", "EXPIRED", "CANCELLED"],
  CONFIRMED: ["PROCESSING", "CANCELLED"],
  PROCESSING: ["SHIPPED", "CANCELLED"],
  SHIPPED: ["COMPLETED"],
  COMPLETED: [],
  CANCELLED: [],
  EXPIRED: [],
  REJECTED_OUT_OF_STOCK: [],
};

/** What staff may do through `advanceOrder` (the rest is system or customer driven). */
export const STAFF_TRANSITIONS: Partial<Record<OrderStatus, readonly OrderStatus[]>> = {
  PENDING_PAYMENT: ["CANCELLED"],
  CONFIRMED: ["PROCESSING", "CANCELLED"],
  PROCESSING: ["SHIPPED", "CANCELLED"],
  SHIPPED: ["COMPLETED"],
};

/** Where the customer may cancel. */
export const CUSTOMER_CANCELLABLE: readonly OrderStatus[] = ["PENDING_PAYMENT", "CONFIRMED"];

export const TERMINAL_STATUSES: readonly OrderStatus[] = ["COMPLETED", "CANCELLED", "EXPIRED", "REJECTED_OUT_OF_STOCK"];

/** Statuses an order only reaches once the inventory check accepted it and that have not been given up on. */
export const CART_CLEARING_STATUSES: readonly OrderStatus[] = ["PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED"];

export const canTransition =(from: OrderStatus, to: OrderStatus): boolean => ORDER_TRANSITIONS[from].includes(to);

const iso = (ms: number) => new Date(ms).toISOString();

function illegal(order: Order, to: OrderStatus | "PAYMENT", message: string) {
  return commerceError("ILLEGAL_TRANSITION", message, { from: order.status, to });
}

/** The only way an order's status changes: asserts the table and appends to `statusHistory`. */
function moveTo(order: Order, status: OrderStatus, at: string, by?: string): void {
  if (!canTransition(order.status, status)) throw new Error(`Illegal transition ${order.status} -> ${status}`);
  order.status = status;
  order.updatedAt = at;
  order.statusHistory.push(by ? { status, at, by } : { status, at });
}

/** Order snapshot seal: any later edit to the stored snapshot is detectable. */
export function sealOf(order: Pick<Order, "code" | "userId" | "placedAt" | "lines" | "subtotal" | "shippingFee" | "discount" | "total" | "currency" | "shippingAddress">): string {
  const { code, userId, placedAt, lines, subtotal, shippingFee, discount, total, currency, shippingAddress } = order;
  return fingerprint(JSON.stringify([code, userId, placedAt, lines, subtotal, shippingFee, discount, total, currency, shippingAddress]));
}

function refundedTotal(order: Order): number {
  return order.refunds.reduce((s, r) => s + r.amount, 0);
}

/** Money still refundable on a paid order. */
export function refundableAmount(order: Order): number {
  return order.payment.status === "SUCCEEDED" || order.payment.status === "PARTIALLY_REFUNDED" ? order.payment.amount - refundedTotal(order) : 0;
}

function release(order: Order): void {
  if (order.reservation === "HELD") order.reservation = "RELEASED";
  delete order.expiresAt;
}

// ---------------------------------------------------------------- lazy evaluation

interface DueEvent {
  at: number;
  kind: "CHECK" | "EXPIRE";
  order: Order;
}

function nextDueEvent(db: MockDb, nowMs: number): DueEvent | undefined {
  let best: DueEvent | undefined;
  for (const order of db.orders) {
    let event: DueEvent | undefined;
    if (order.status === "PENDING_INVENTORY" && order.inventoryCheckAt) event = { at: Date.parse(order.inventoryCheckAt), kind: "CHECK", order };
    else if (order.status === "PENDING_PAYMENT" && order.expiresAt) event = { at: Date.parse(order.expiresAt), kind: "EXPIRE", order };
    if (event && event.at <= nowMs && (!best || event.at < best.at)) best = event;
  }
  return best;
}

export function hasDueEvents(db: MockDb, nowMs: number): boolean {
  return nextDueEvent(db, nowMs) !== undefined;
}

/** Unavailable lines of an order or request, as requested vs available. */
export function findShortages(db: MockDb, lines: { productId: string; variantSku?: string; quantity: number; name?: string }[], catalog: CatalogReader): StockShortage[] {
  const shortages: StockShortage[] = [];
  for (const line of lines) {
    const product: Product | undefined = catalog.getProduct(line.productId);
    const available = product ? availableUnitsIn(db, product, line.variantSku) : 0;
    if (line.quantity > available) {
      shortages.push({ productId: line.productId, ...(line.variantSku ? { variantSku: line.variantSku } : {}), name: line.name ?? product?.name ?? line.productId, requested: line.quantity, available });
    }
  }
  return shortages;
}

function resolveInventoryCheck(db: MockDb, order: Order, at: number, catalog: CatalogReader): void {
  const when = iso(at);
  delete order.inventoryCheckAt;
  const shortages = findShortages(db, order.lines, catalog);
  if (shortages.length > 0) {
    order.shortages = shortages;
    order.reservation = "NONE";
    moveTo(order, "REJECTED_OUT_OF_STOCK", when, SYSTEM_ACTOR);
    return;
  }
  order.reservation = "HELD";
  if (order.payment.method === "COD") {
    moveTo(order, "CONFIRMED", when, SYSTEM_ACTOR);
  } else {
    order.expiresAt = iso(Date.parse(order.placedAt) + HOLD_DURATION_MS);
    moveTo(order, "PENDING_PAYMENT", when, SYSTEM_ACTOR);
  }
}

function expire(order: Order, at: number): void {
  const when = iso(at);
  release(order);
  order.payment.status = "EXPIRED";
  order.expiredReason = "HOLD_LAPSED";
  moveTo(order, "EXPIRED", when, SYSTEM_ACTOR);
}

/**
 * Applies every transition due at `nowMs`, in time order. Returns the same object when nothing was
 * due, otherwise a modified copy. Safe to call repeatedly.
 */
export function settle(db: MockDb, nowMs: number, catalog: CatalogReader): MockDb {
  if (!hasDueEvents(db, nowMs)) return db;
  const draft = structuredClone(db);
  for (let guard = 0; guard < 10_000; guard += 1) {
    const event = nextDueEvent(draft, nowMs);
    if (!event) break;
    if (event.kind === "CHECK") resolveInventoryCheck(draft, event.order, event.at, catalog);
    else expire(event.order, event.at);
  }
  return draft;
}

// ---------------------------------------------------------------- placement

const VN_OFFSET_MS = 7 * 3_600_000;

function nextOrderCode(db: MockDb, nowMs: number): string {
  const d = new Date(nowMs + VN_OFFSET_MS);
  const day = `${d.getUTCFullYear()}${String(d.getUTCMonth() + 1).padStart(2, "0")}${String(d.getUTCDate()).padStart(2, "0")}`;
  const seq = (db.orderSeq[day] ?? 0) + 1;
  db.orderSeq[day] = seq;
  return `SS${day}${String(seq).padStart(4, "0")}`;
}

export function snapshotAddress(address: Address): ShippingAddressSnapshot {
  return {
    recipient: address.recipient,
    phone: address.phone,
    label: address.label,
    street: address.street,
    ward: address.ward,
    district: address.district,
    province: address.province,
    fullAddress: [address.street, address.ward, address.district, address.province].join(", "),
  };
}

/**
 * Recomputes everything from the catalog, re-validates stock and stores the order with an immutable
 * price snapshot, in PENDING_INVENTORY. The inventory check completes later (`settle`).
 */
export function placeOrder(db: MockDb, nowMs: number, userId: string, input: PlaceOrderInput, catalog: CatalogReader): Order {
  const key = input.idempotencyKey;
  if (key && db.idempotency[key]) {
    const prior = db.orders.find((o) => o.code === db.idempotency[key]);
    if (prior) return prior;
  }
  if (!PAYMENT_METHODS.includes(input.paymentMethod)) {
    throw commerceError("INVALID_PAYMENT_METHOD", "Phương thức thanh toán không hợp lệ.", { paymentMethod: input.paymentMethod });
  }
  const address = db.addresses[userId]?.find((a) => a.id === input.addressId);
  if (!address) throw commerceError("INVALID_ADDRESS", "Địa chỉ giao hàng không hợp lệ. Vui lòng chọn lại.", { addressId: input.addressId });

  const quote: Quote = buildQuote(input.lines, catalog, nowMs);
  const shortages = findShortages(db, quote.lines, catalog);
  if (shortages.length > 0) throw commerceError("OUT_OF_STOCK", "Một số sản phẩm không đủ hàng.", { lines: shortages });
  if (input.quoteToken !== undefined && input.quoteToken !== quote.quoteToken) {
    throw commerceError("PRICE_CHANGED", "Giá đã thay đổi. Vui lòng xem lại và xác nhận đơn hàng.", { quote });
  }

  const at = iso(nowMs);
  const order: Order = {
    code: nextOrderCode(db, nowMs),
    userId,
    status: "PENDING_INVENTORY",
    placedAt: at,
    updatedAt: at,
    statusHistory: [{ status: "PENDING_INVENTORY", at, by: CUSTOMER_ACTOR }],
    lines: quote.lines,
    subtotal: quote.subtotal,
    shippingFee: quote.shippingFee,
    discount: quote.discount,
    total: quote.total,
    currency: CURRENCY,
    shippingAddress: snapshotAddress(address),
    seal: "",
    shipping: { method: DEFAULT_SHIPPING_METHOD },
    payment: { method: input.paymentMethod, status: "PENDING", amount: quote.total, attempts: [] },
    refunds: [],
    reservation: "NONE",
    inventoryCheckAt: iso(nowMs + INVENTORY_CHECK_LATENCY_MS),
  };
  order.seal = sealOf(order);
  db.orders.push(order);
  if (key) db.idempotency[key] = order.code;
  return order;
}

// ---------------------------------------------------------------- customer / payment actions

function find(db: MockDb, code: string): Order {
  const order = db.orders.find((o) => o.code === code);
  if (!order) throw commerceError("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.", { code });
  return order;
}
export { find as findOrder };

/** Refunds whatever is still refundable (used when a paid order is cancelled). */
function refundRemaining(order: Order, at: string, reason: string): void {
  const amount = refundableAmount(order);
  if (amount <= 0) return;
  order.refunds.push({ at, amount, reason });
  order.payment.status = "REFUNDED";
}

function cancelInternal(order: Order, by: "customer" | "staff", reason: string | undefined, nowMs: number, actor: string): void {
  const at = iso(nowMs);
  release(order);
  moveTo(order, "CANCELLED", at, actor);
  order.cancelledAt = at;
  order.cancelledBy = by;
  const trimmed = reason?.trim();
  if (trimmed) order.cancelReason = trimmed;
  refundRemaining(order, at, "Hủy đơn hàng");
}

/**
 * Claims the one-time right to take the order's lines out of the cart. Granted (returns the lines) only when the
 * inventory check accepted the order and nobody claimed it before; rejected, expired, cancelled and still-checking
 * orders never consume the cart. Returns null otherwise, so repeating the call is harmless.
 */
export function claimCartClear(order: Order): Order["lines"] | null {
  if (order.cartCleared || !CART_CLEARING_STATUSES.includes(order.status)) return null;
  order.cartCleared = true;
  return order.lines;
}

/** Customer cancel: only PENDING_PAYMENT and CONFIRMED. Cancelling a cancelled order is a no-op. */
export function cancelOrder(db: MockDb, nowMs: number, code: string, reason?: string): Order {
  const order = find(db, code);
  if (order.status === "CANCELLED") return order;
  if (!CUSTOMER_CANCELLABLE.includes(order.status)) throw illegal(order, "CANCELLED", "Đơn hàng ở trạng thái này không thể tự hủy.");
  cancelInternal(order, "customer", reason, nowMs, CUSTOMER_ACTOR);
  return order;
}

/**
 * The gateway's verdict for a Mock Payment order. Success inside the hold confirms the order; failure only
 * logs an attempt (retry allowed while the hold lasts). A success that arrives after the order has expired or
 * been cancelled is logged as LATE_IGNORED and changes nothing.
 */
export function reportPaymentResult(db: MockDb, nowMs: number, code: string, result: "success" | "failure"): Order {
  const order = find(db, code);
  const at = iso(nowMs);
  const { payment } = order;
  if (payment.method === "COD" && !payment.switchedToCodAt) throw illegal(order, "PAYMENT", "Đơn hàng thanh toán khi nhận hàng không có giao dịch trực tuyến.");
  if (order.status === "PENDING_INVENTORY" || order.status === "REJECTED_OUT_OF_STOCK") throw illegal(order, "PAYMENT", "Đơn hàng chưa thể thanh toán.");
  if (payment.status === "SUCCEEDED" || payment.status === "REFUNDED" || payment.status === "PARTIALLY_REFUNDED") return order;

  if (order.status === "PENDING_PAYMENT" && payment.method === "MOCK_PAYMENT") {
    if (result === "failure") {
      payment.attempts.push({ at, result: "FAILED" });
      order.updatedAt = at;
    } else {
      payment.attempts.push({ at, result: "SUCCEEDED" });
      payment.status = "SUCCEEDED";
      payment.paidAt = at;
      delete order.expiresAt;
      moveTo(order, "CONFIRMED", at, SYSTEM_ACTOR);
    }
    return order;
  }
  // A repeated late callback adds nothing new, so consecutive LATE_IGNORED entries collapse.
  if (result === "success" && payment.attempts[payment.attempts.length - 1]?.result !== "LATE_IGNORED") {
    payment.attempts.push({ at, result: "LATE_IGNORED" });
    order.updatedAt = at;
  }
  return order;
}

/** While the hold is open the customer may pay on delivery instead: CONFIRMED, hold no longer expires, payment stays PENDING. */
export function switchToCod(db: MockDb, nowMs: number, code: string): Order {
  const order = find(db, code);
  if (order.payment.method === "COD" && order.payment.switchedToCodAt && order.status !== "PENDING_PAYMENT") return order;
  if (order.status !== "PENDING_PAYMENT" || order.payment.method !== "MOCK_PAYMENT") {
    throw illegal(order, "CONFIRMED", "Chỉ có thể chuyển sang thanh toán khi nhận hàng khi đơn hàng đang chờ thanh toán.");
  }
  const at = iso(nowMs);
  order.payment.method = "COD";
  order.payment.switchedToCodAt = at;
  delete order.expiresAt;
  moveTo(order, "CONFIRMED", at, CUSTOMER_ACTOR);
  return order;
}

// ---------------------------------------------------------------- staff actions

/** The system's name on movements and status changes it writes itself. */
export const SYSTEM_ACTOR = "Hệ thống";
/** The customer as an actor in the status history (never a name). */
export const CUSTOMER_ACTOR = "Khách hàng";
/** What admin history says for a staff step recorded before staff names were kept. */
export const UNKNOWN_STAFF_ACTOR = "Nhân viên cửa hàng";

/** The immutable stock-history line for an order line handed over: the on-hand falls by the shipped quantity. */
export function shippedMovement(db: Pick<MockDb, "movements">, order: Pick<Order, "code">, line: OrderLine, before: number, at: string): StockMovement {
  const after = Math.max(0, before - line.quantity);
  return {
    id: `s${(db.movements?.length ?? 0) + 1}`,
    at,
    productId: line.productId,
    sku: line.sku,
    ...(line.variantSku ? { variantSku: line.variantSku } : {}),
    before,
    after,
    delta: after - before,
    reason: "SHIPPED",
    by: SYSTEM_ACTOR,
    orderCode: order.code,
  };
}

/** Applies staff-supplied shipping fields only when they are non-empty; nothing is ever generated. */
function applyShippingInput(order: Order, input: AdvanceInput | undefined): void {
  if (!input) return;
  const carrier = input.carrier?.trim();
  const trackingCode = input.trackingCode?.trim();
  const estimatedDelivery = input.estimatedDelivery?.trim();
  const note = input.note?.trim();
  if (estimatedDelivery && !/^\d{4}-\d{2}-\d{2}$/.test(estimatedDelivery)) {
    throw commerceError("VALIDATION_FAILED", "Ngày giao dự kiến không hợp lệ.", { fields: { estimatedDelivery: "Dùng định dạng năm-tháng-ngày." } });
  }
  const shipping = order.shipping ?? { method: DEFAULT_SHIPPING_METHOD };
  if (carrier) shipping.carrier = carrier;
  if (trackingCode) shipping.trackingCode = trackingCode;
  if (estimatedDelivery) shipping.estimatedDelivery = estimatedDelivery;
  if (note) shipping.note = note;
  order.shipping = shipping;
}

/** Who performs a staff step (recorded in the status history) and the status the screen believed the order was in. */
export interface StaffStepOptions {
  actor?: string;
  expectedFrom?: OrderStatus;
  /** Back-office actions: an order already in the target status is refused, not treated as a repeat that changes nothing. */
  strict?: boolean;
}

/**
 * Staff transition, guarded by `STAFF_TRANSITIONS`. SHIPPED converts the reservation into the onHand
 * decrement and writes one `SHIPPED` stock movement per line (system-written, carrying the order code; 0020).
 * Moving to the status the order is already in is a no-op.
 */
export function advanceOrder(db: MockDb, nowMs: number, code: string, to: OrderStatus, input: AdvanceInput | undefined, catalog: CatalogReader, options: StaffStepOptions = {}): Order {
  const order = find(db, code);
  // Stale-state refusal (0021): the screen acted on the status it showed; if the order moved on meanwhile nothing happens, not even the no-op.
  if (options.expectedFrom && order.status !== options.expectedFrom) throw illegal(order, to, "Đơn hàng vừa được cập nhật nên không thể thực hiện thao tác này.");
  if (order.status === to && !options.strict) return order;
  if (!STAFF_TRANSITIONS[order.status]?.includes(to)) throw illegal(order, to, "Không thể chuyển đơn hàng sang trạng thái này.");
  const at = iso(nowMs);
  applyShippingInput(order, input);
  if (to === "CANCELLED") {
    cancelInternal(order, "staff", input?.reason, nowMs, options.actor ?? UNKNOWN_STAFF_ACTOR);
    return order;
  }
  moveTo(order, to, at, options.actor ?? UNKNOWN_STAFF_ACTOR);
  if (to === "SHIPPED" && order.reservation === "HELD") {
    for (const line of order.lines) {
      const key = stockKey(line.productId, line.variantSku);
      const product = catalog.getProduct(line.productId);
      const before = product ? onHandUnits(db, product, line.variantSku) : undefined;
      db.shipped[key] = (db.shipped[key] ?? 0) + line.quantity;
      if (before !== undefined) (db.movements ??= []).push(shippedMovement(db, order, line, before, at));
    }
    order.reservation = "CONVERTED";
  }
  return order;
}

/** Staff records that cash was collected on delivery. COD only; the payment is otherwise never touched by customers. */
export function markCodPaid(db: MockDb, nowMs: number, code: string): Order {
  const order = find(db, code);
  if (order.payment.method !== "COD") throw illegal(order, "PAYMENT", "Chỉ đơn thanh toán khi nhận hàng mới ghi nhận được tiền thu hộ.");
  if (order.payment.status === "SUCCEEDED") return order;
  if (order.payment.status !== "PENDING" || (order.status !== "SHIPPED" && order.status !== "COMPLETED")) {
    throw illegal(order, "PAYMENT", "Chỉ ghi nhận thu tiền khi đơn hàng đã được giao.");
  }
  const at = iso(nowMs);
  order.payment.status = "SUCCEEDED";
  order.payment.paidAt = at;
  order.updatedAt = at;
  return order;
}

/** Simulated refund. Partial until the whole payment is returned, then REFUNDED. */
export function refundOrder(db: MockDb, nowMs: number, code: string, amount: number, reason = "Hoàn tiền"): Order {
  const order = find(db, code);
  const remaining = refundableAmount(order);
  if (!Number.isInteger(amount) || amount <= 0) throw commerceError("INVALID_REFUND", "Số tiền hoàn phải là số nguyên dương.", { amount });
  if (remaining <= 0) throw commerceError("INVALID_REFUND", "Đơn hàng không có khoản thanh toán nào để hoàn tiền.", { amount });
  if (amount > remaining) throw commerceError("INVALID_REFUND", "Số tiền hoàn vượt quá số tiền còn có thể hoàn.", { amount, remaining });
  const at = iso(nowMs);
  const refund: Refund = { at, amount, reason };
  order.refunds.push(refund);
  order.payment.status = refundableAmount(order) === 0 ? "REFUNDED" : "PARTIALLY_REFUNDED";
  order.updatedAt = at;
  return order;
}

/** Tamper check for a stored order: the seal must match the snapshot. */
export function verifySeal(order: Order): boolean {
  return order.seal === sealOf(order);
}
