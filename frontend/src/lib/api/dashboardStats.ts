import type { DashboardProduct, DashboardStats, DayCount, InventorySku, StatusCount } from "../models/admin";
import type { Order } from "../models/order";
import { getStockStatus } from "../stock";
import { vietnamDate } from "./accountRules";
import { ORDER_STATUSES, vnDay } from "./orderList";

/** Days shown by the "orders per day" chart, today included. */
export const DASHBOARD_DAYS = 14;

const DAY_MS = 86_400_000;

/**
 * The dashboard's figures (ticket 0017), pure. Definitions:
 * - total orders: every order, whatever its status;
 * - awaiting processing: status CONFIRMED (confirmed, staff have not started preparing);
 * - in delivery: status SHIPPED;
 * - products: all products, of which `hidden` ones are counted separately;
 * - low / out of stock: active SKUs whose reservation-aware `available` units are 1 to 4 / 0 (hidden products included,
 *   deactivated variants not; the inventory screen of 0020 counts the same way);
 * - by status: only statuses that have orders, in lifecycle order;
 * - per day: orders placed on each of the last 14 days in store time (Vietnam), oldest first, today last.
 * No revenue figure: it was not requested.
 */
export function dashboardStats(orders: readonly Pick<Order, "status" | "placedAt">[], products: readonly DashboardProduct[], inventory: readonly InventorySku[], now: number): DashboardStats {
  const counts = new Map<string, number>();
  const perDayCounts = new Map<string, number>();
  for (const order of orders) {
    counts.set(order.status, (counts.get(order.status) ?? 0) + 1);
    const day = vnDay(order.placedAt);
    perDayCounts.set(day, (perDayCounts.get(day) ?? 0) + 1);
  }

  const byStatus: StatusCount[] = ORDER_STATUSES.filter((s) => counts.has(s)).map((status) => ({ status, count: counts.get(status)! }));

  const perDay: DayCount[] = [];
  for (let back = DASHBOARD_DAYS - 1; back >= 0; back -= 1) {
    const date = vietnamDate(now - back * DAY_MS);
    perDay.push({ date, count: perDayCounts.get(date) ?? 0 });
  }

  let lowStockSkus = 0;
  let outOfStockSkus = 0;
  for (const sku of inventory) {
    const status = getStockStatus(sku.available);
    if (status === "LOW_STOCK") lowStockSkus += 1;
    else if (status === "OUT_OF_STOCK") outOfStockSkus += 1;
  }

  return {
    totalOrders: orders.length,
    awaitingProcessing: counts.get("CONFIRMED") ?? 0,
    inDelivery: counts.get("SHIPPED") ?? 0,
    totalProducts: products.length,
    hiddenProducts: products.filter((p) => p.hidden).length,
    lowStockSkus,
    outOfStockSkus,
    byStatus,
    perDay,
  };
}
