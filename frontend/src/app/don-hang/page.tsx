import type { Metadata } from "next";
import { Suspense } from "react";
import { OrderListPage, OrderListSkeleton } from "@/features/order/OrderListPage";

export const metadata: Metadata = { title: "Đơn hàng của tôi" };

export default function Page() {
  return (
    <Suspense
      fallback={
        <div className="mx-auto max-w-7xl px-3 pt-4 md:px-8">
          <OrderListSkeleton />
        </div>
      }
    >
      <OrderListPage />
    </Suspense>
  );
}
