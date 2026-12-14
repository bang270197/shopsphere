import { describe, expect, it } from "vitest";
import type { InventorySku } from "../models/admin";
import type { OrderStatus } from "../models/order";
import { DASHBOARD_DAYS, dashboardStats } from "./dashboardStats";
import { ORDER_STATUSES } from "./orderList";

// 12/12/2026 10:00 in Vietnam.
const NOW = Date.UTC(2026, 11, 12, 3, 0, 0);
const HOUR = 3_600_000;
const DAY = 24 * HOUR;

const order = (status: OrderStatus, ms: number = NOW) => ({ status, placedAt: new Date(ms).toISOString() });
const sku = (available: number, id = `p${available}`): InventorySku => ({ productId: id, sku: id, onHand: available, reserved: 0, available });

describe("dashboardStats", () => {
  it("is all zeros with sensible shape for empty data", () => {
    const stats = dashboardStats([], [], [], NOW);
    expect(stats).toMatchObject({ totalOrders: 0, awaitingProcessing: 0, inDelivery: 0, totalProducts: 0, hiddenProducts: 0, lowStockSkus: 0, outOfStockSkus: 0, byStatus: [] });
    expect(stats.perDay).toHaveLength(DASHBOARD_DAYS);
    expect(stats.perDay.every((d) => d.count === 0)).toBe(true);
  });

  it("counts every order in the total, whatever its status", () => {
    const orders = ORDER_STATUSES.map((s) => order(s));
    expect(dashboardStats(orders, [], [], NOW).totalOrders).toBe(9);
  });

  it("defines awaiting processing as CONFIRMED and in delivery as SHIPPED only", () => {
    const orders = [order("CONFIRMED"), order("CONFIRMED"), order("PROCESSING"), order("PENDING_PAYMENT"), order("SHIPPED"), order("COMPLETED"), order("CANCELLED")];
    const stats = dashboardStats(orders, [], [], NOW);
    expect(stats.awaitingProcessing).toBe(2);
    expect(stats.inDelivery).toBe(1);
  });

  it("lists only statuses that have orders, in lifecycle order, with counts", () => {
    const orders = [order("SHIPPED"), order("CONFIRMED"), order("CONFIRMED"), order("EXPIRED")];
    expect(dashboardStats(orders, [], [], NOW).byStatus).toEqual([
      { status: "CONFIRMED", count: 2 },
      { status: "SHIPPED", count: 1 },
      { status: "EXPIRED", count: 1 },
    ]);
  });

  it("counts every product and the hidden ones separately", () => {
    const products = [{ id: "a" }, { id: "b", hidden: true }, { id: "c", hidden: false }, { id: "d", hidden: true }];
    const stats = dashboardStats([], products, [], NOW);
    expect(stats.totalProducts).toBe(4);
    expect(stats.hiddenProducts).toBe(2);
  });

  it("splits SKUs into low (1 to 4 available) and out (0), by available units", () => {
    const inventory = [sku(0, "a"), sku(1, "b"), sku(4, "c"), sku(5, "d"), sku(40, "e"), sku(0, "f")];
    const stats = dashboardStats([], [], inventory, NOW);
    expect(stats.lowStockSkus).toBe(2);
    expect(stats.outOfStockSkus).toBe(2);
  });

  it("uses available, not on-hand: a held SKU reads low even with stock on the shelf", () => {
    const held: InventorySku = { productId: "a", sku: "a", onHand: 10, reserved: 8, available: 2 };
    expect(dashboardStats([], [], [held], NOW).lowStockSkus).toBe(1);
  });

  it("gives 14 days, oldest first and today last, zero days included", () => {
    const { perDay } = dashboardStats([order("CONFIRMED", NOW), order("CONFIRMED", NOW - DAY), order("COMPLETED", NOW - 13 * DAY)], [], [], NOW);
    expect(perDay).toHaveLength(14);
    expect(perDay[13]).toEqual({ date: "2026-12-12", count: 1 });
    expect(perDay[12]).toEqual({ date: "2026-12-11", count: 1 });
    expect(perDay[0]).toEqual({ date: "2026-11-29", count: 1 });
    expect(perDay.slice(1, 12).every((d) => d.count === 0)).toBe(true);
  });

  it("leaves orders older than 14 days out of the daily series but keeps them in the totals", () => {
    const stats = dashboardStats([order("COMPLETED", NOW - 14 * DAY), order("COMPLETED", NOW - 60 * DAY)], [], [], NOW);
    expect(stats.perDay.reduce((s, d) => s + d.count, 0)).toBe(0);
    expect(stats.totalOrders).toBe(2);
  });

  it("assigns days in store time (Vietnam), not UTC", () => {
    // 2026-12-11 18:30 UTC is already 12/12 01:30 in Vietnam.
    const late = Date.UTC(2026, 11, 11, 18, 30);
    expect(dashboardStats([order("CONFIRMED", late)], [], [], NOW).perDay[13].count).toBe(1);
  });
});
