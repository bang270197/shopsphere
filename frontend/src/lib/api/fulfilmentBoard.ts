import type { AdminOrder, FulfilmentBoard, FulfilmentItem, FulfilmentTab } from "../models/admin";
import type { Order, OrderStatus } from "../models/order";

/**
 * The fulfilment work board as a pure function (ticket 0022). Each list is one order status, taken from the order status alone:
 * delivery state is never inferred from payment, so a Mock Payment order still waiting for its payment (`PENDING_PAYMENT`,
 * not confirmed) is in no list. Lists are oldest first (FIFO) by when the order entered its status; the "recent" list
 * (completed in the last 7 days) is newest first because it is a log, not a queue.
 */

export const FULFILMENT_TABS: readonly FulfilmentTab[] = ["prepare", "processing", "shipping", "recent"];
export const RECENT_DAYS = 7;

export const TAB_STATUS: Record<FulfilmentTab, OrderStatus> = { prepare: "CONFIRMED", processing: "PROCESSING", shipping: "SHIPPED", recent: "COMPLETED" };

/** When the order entered its current status (the last matching history entry), falling back to when it was placed. */
export function sinceOf(order: Pick<Order, "status" | "statusHistory" | "placedAt">): string {
  for (let i = order.statusHistory.length - 1; i >= 0; i -= 1) {
    if (order.statusHistory[i].status === order.status) return order.statusHistory[i].at;
  }
  return order.placedAt;
}

export function fulfilmentBoard(rows: readonly AdminOrder[], nowMs: number, unverified = 0): FulfilmentBoard {
  const lists: Record<FulfilmentTab, FulfilmentItem[]> = { prepare: [], processing: [], shipping: [], recent: [] };
  const cutoff = nowMs - RECENT_DAYS * 86_400_000;
  for (const { order, customer } of rows) {
    const tab = FULFILMENT_TABS.find((t) => TAB_STATUS[t] === order.status);
    if (!tab) continue;
    const since = sinceOf(order);
    if (tab === "recent" && Date.parse(since) < cutoff) continue;
    lists[tab].push({ order, customer, since });
  }
  const byAge = (a: FulfilmentItem, b: FulfilmentItem) => Date.parse(a.since) - Date.parse(b.since) || a.order.code.localeCompare(b.order.code);
  for (const tab of FULFILMENT_TABS) lists[tab].sort(tab === "recent" ? (a, b) => byAge(b, a) : byAge);
  const counts = Object.fromEntries(FULFILMENT_TABS.map((t) => [t, lists[t].length])) as Record<FulfilmentTab, number>;
  return { lists, counts, unverified, asOf: nowMs };
}
