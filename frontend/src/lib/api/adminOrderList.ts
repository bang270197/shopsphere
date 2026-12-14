import type { AdminOrder, AdminOrderPage, AdminOrderQuery } from "../models/admin";
import type { OrderStatus, OrderTabCounts } from "../models/order";
import { shownPaymentStatus } from "../orderRules";
import { foldText } from "../slug";
import { commerceError } from "./commerceErrors";
import { DEFAULT_PAGE_SIZE, ORDER_STATUSES, assertValidDateRange, sortNewestFirst, vnDay } from "./orderList";

/**
 * The back-office order list as pure functions (ticket 0021): search over code, customer name and phone, the filters
 * (order status, payment status, payment method, placement dates), per-status counts, newest-first order and paging.
 * Kept free of storage, clocks and permissions so every rule is tested alone; the adapter loads, verifies and gates.
 */

const digitsOf = (text: string) => text.replace(/\D/g, "");

function matchesText(row: AdminOrder, q: string | undefined): boolean {
  const folded = q ? foldText(q) : "";
  if (!folded) return true;
  const { order, customer } = row;
  const compact = folded.replace(/[\s.\-]/g, "");
  if (compact && order.code.toLowerCase().includes(compact)) return true;
  if ([customer.name, order.shippingAddress.recipient].some((name) => foldText(name).includes(folded))) return true;
  const wanted = digitsOf(q ?? "");
  return wanted.length >= 3 && [customer.phone, order.shippingAddress.phone].some((phone) => digitsOf(phone).includes(wanted));
}

function matchesExceptStatus(row: AdminOrder, query: AdminOrderQuery): boolean {
  const { order } = row;
  if (!matchesText(row, query.q)) return false;
  if (query.paymentMethod && order.payment.method !== query.paymentMethod) return false;
  if (query.paymentStatus && shownPaymentStatus(order) !== query.paymentStatus) return false;
  const day = vnDay(order.placedAt);
  if (query.from !== undefined && day < query.from) return false;
  if (query.to !== undefined && day > query.to) return false;
  return true;
}

/** Per-status counts under every filter except the status filter, so a chip never promises more than it shows. */
export function adminOrderCounts(rows: readonly AdminOrder[], query: AdminOrderQuery): OrderTabCounts {
  const byStatus = Object.fromEntries(ORDER_STATUSES.map((s) => [s, 0])) as Record<OrderStatus, number>;
  let all = 0;
  for (const row of rows) {
    if (!matchesExceptStatus(row, query)) continue;
    byStatus[row.order.status] += 1;
    all += 1;
  }
  return { all, byStatus };
}

/** Filters, counts, sorts and pages the verified orders. Throws `VALIDATION_FAILED` on a bad date range or paging values. */
export function adminOrderListQuery(rows: readonly AdminOrder[], query: AdminOrderQuery = {}, unverified = 0): AdminOrderPage {
  assertValidDateRange(query.from, query.to);
  const offset = query.offset ?? 0;
  const limit = query.limit ?? DEFAULT_PAGE_SIZE;
  if (!Number.isInteger(offset) || offset < 0 || !Number.isInteger(limit) || limit < 1) {
    throw commerceError("VALIDATION_FAILED", "Phân trang không hợp lệ.", { fields: { limit: "Số đơn hàng mỗi trang không hợp lệ." } });
  }
  const matching = rows.filter((row) => matchesExceptStatus(row, query) && (!query.status || row.order.status === query.status));
  const byOrder = new Map(matching.map((row) => [row.order.code, row]));
  const sorted = sortNewestFirst(matching.map((row) => row.order)).map((order) => byOrder.get(order.code) as AdminOrder);
  return { items: sorted.slice(offset, offset + limit), total: sorted.length, counts: adminOrderCounts(rows, query), overall: rows.length, unverified };
}
