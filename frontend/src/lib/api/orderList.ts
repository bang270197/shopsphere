import type { Order, OrderListQuery, OrderListResult, OrderStatus, OrderTabCounts } from "../models/order";
import { shownPaymentStatus } from "../orderRules";
import { commerceError } from "./commerceErrors";

/**
 * The customer's order list as pure functions (ticket 0013): search, filters, tab counts, ordering and paging over
 * orders the adapter already loaded, settled and verified. Kept free of storage and clocks so every rule is tested alone.
 */

export const DEFAULT_PAGE_SIZE = 10;

export const ORDER_STATUSES: readonly OrderStatus[] = [
  "PENDING_INVENTORY",
  "PENDING_PAYMENT",
  "CONFIRMED",
  "PROCESSING",
  "SHIPPED",
  "COMPLETED",
  "CANCELLED",
  "EXPIRED",
  "REJECTED_OUT_OF_STOCK",
];

const VN_OFFSET_MS = 7 * 3_600_000;

/** The calendar day (`YYYY-MM-DD`) of an instant in store time (Vietnam), whatever the machine's time zone. */
export function vnDay(iso: string): string {
  return new Date(Date.parse(iso) + VN_OFFSET_MS).toISOString().slice(0, 10);
}

/** True for a real calendar date written `YYYY-MM-DD` (rejects `2026-02-30` and `2026-1-5`). */
export function isIsoDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(`${value}T00:00:00.000Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().slice(0, 10) === value;
}

/** Search text for an order code: spaces removed, upper-cased. */
export function normalizeCodeQuery(q: string): string {
  return q.replace(/\s+/g, "").toUpperCase();
}

/** Throws VALIDATION_FAILED for a malformed or inverted date range; otherwise returns normally. */
export function assertValidDateRange(from: string | undefined, to: string | undefined): void {
  const fields: Record<string, string> = {};
  if (from !== undefined && !isIsoDate(from)) fields.from = "Ngày bắt đầu không hợp lệ.";
  if (to !== undefined && !isIsoDate(to)) fields.to = "Ngày kết thúc không hợp lệ.";
  if (Object.keys(fields).length === 0 && from !== undefined && to !== undefined && from > to) fields.to = "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.";
  if (Object.keys(fields).length > 0) throw commerceError("VALIDATION_FAILED", "Khoảng ngày không hợp lệ.", { fields });
}

/** Newest first; equal instants fall back to the code so the order is stable. */
export function sortNewestFirst(orders: readonly Order[]): Order[] {
  return [...orders].sort((a, b) => Date.parse(b.placedAt) - Date.parse(a.placedAt) || (a.code < b.code ? 1 : a.code > b.code ? -1 : 0));
}

function matchesExceptStatus(order: Order, query: OrderListQuery): boolean {
  const code = query.q !== undefined ? normalizeCodeQuery(query.q) : "";
  if (code && !order.code.toUpperCase().includes(code)) return false;
  if (query.paymentStatuses?.length) {
    const shown = shownPaymentStatus(order);
    if (shown === null || !query.paymentStatuses.includes(shown)) return false;
  }
  const day = vnDay(order.placedAt);
  if (query.from !== undefined && day < query.from) return false;
  if (query.to !== undefined && day > query.to) return false;
  return true;
}

/** Per-status and overall counts under every filter except the status filter. */
export function tabCounts(orders: readonly Order[], query: OrderListQuery): OrderTabCounts {
  const byStatus = Object.fromEntries(ORDER_STATUSES.map((s) => [s, 0])) as Record<OrderStatus, number>;
  let all = 0;
  for (const order of orders) {
    if (!matchesExceptStatus(order, query)) continue;
    byStatus[order.status] += 1;
    all += 1;
  }
  return { all, byStatus };
}

/**
 * Filters, counts, sorts and pages an already-verified list of one customer's orders. Throws VALIDATION_FAILED on a
 * bad date range or paging values. `unverified` is passed through from the adapter.
 */
export function orderListQuery(orders: readonly Order[], query: OrderListQuery = {}, unverified = 0): OrderListResult {
  assertValidDateRange(query.from, query.to);
  const offset = query.offset ?? 0;
  const limit = query.limit ?? DEFAULT_PAGE_SIZE;
  if (!Number.isInteger(offset) || offset < 0 || !Number.isInteger(limit) || limit < 1) {
    throw commerceError("VALIDATION_FAILED", "Phân trang không hợp lệ.", { fields: { limit: "Số đơn hàng mỗi trang không hợp lệ." } });
  }
  const statuses = query.statuses?.length ? query.statuses : undefined;
  const matching = orders.filter((o) => matchesExceptStatus(o, query) && (!statuses || statuses.includes(o.status)));
  const sorted = sortNewestFirst(matching);
  return {
    items: sorted.slice(offset, offset + limit),
    total: sorted.length,
    tabCounts: tabCounts(orders, query),
    overall: orders.length,
    unverified,
  };
}
