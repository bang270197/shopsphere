"use client";

import { listInventory, listReservations, listStockMovements } from "@/lib/api";
import type { AdminInventoryPage, AdminInventoryQuery, StockMovement, StockReservation } from "@/lib/models/admin";
import { useAdminRead, type Load } from "../shared/useAdminRead";

/** Reads through the permission-checked adapter and again whenever the catalog or the mock database changes (an order, a hold lapsing, an adjustment). */
export function useInventoryList(query: AdminInventoryQuery): Load<AdminInventoryPage> & { reload: () => void } {
  return useAdminRead(() => listInventory(query), JSON.stringify(query));
}

export function useReservations(sku?: string): Load<StockReservation[]> & { reload: () => void } {
  return useAdminRead(() => listReservations(sku ? { sku } : {}), `holds:${sku ?? ""}`);
}

export function useStockMovements(sku: string): Load<StockMovement[]> & { reload: () => void } {
  return useAdminRead(() => listStockMovements({ sku }), `moves:${sku}`);
}
