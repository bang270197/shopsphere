"use client";

import { getOrderAdmin, listOrdersAdmin } from "@/lib/api";
import type { AdminOrder, AdminOrderPage, AdminOrderQuery } from "@/lib/models/admin";
import { useAdminRead, type Load } from "../shared/useAdminRead";

/** Reads through the permission-checked adapter; again whenever the mock database changes (an order placed, paid, cancelled, a hold lapsing). */
export function useAdminOrderList(query: AdminOrderQuery): Load<AdminOrderPage> & { reload: () => void } {
  return useAdminRead(() => listOrdersAdmin(query), JSON.stringify(query));
}

export function useAdminOrder(code: string): Load<AdminOrder> & { reload: () => void } {
  return useAdminRead(() => getOrderAdmin(code), code);
}
