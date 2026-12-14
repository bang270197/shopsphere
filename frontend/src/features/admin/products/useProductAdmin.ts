"use client";

import { getProductAdmin, listProductsAdmin } from "@/lib/api";
import type { AdminProduct, AdminProductPage, AdminProductQuery } from "@/lib/models/admin";
import { useAdminRead, type Load } from "../shared/useAdminRead";

export function useProductList(query: AdminProductQuery): Load<AdminProductPage> & { reload: () => void } {
  return useAdminRead(() => listProductsAdmin(query), JSON.stringify(query));
}

export function useAdminProduct(id: string | null): Load<AdminProduct> & { reload: () => void } {
  return useAdminRead(() => (id === null ? Promise.reject(new Error("no id")) : getProductAdmin(id)), id ?? "");
}
