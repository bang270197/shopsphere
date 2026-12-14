import type { Metadata } from "next";
import { Suspense } from "react";
import { AdminOrderListPage } from "@/features/admin/orders/AdminOrderListPage";

export const metadata: Metadata = { title: "Đơn hàng" };

export default function Page() {
  return (
    <Suspense>
      <AdminOrderListPage />
    </Suspense>
  );
}
