import type { Metadata } from "next";
import { Suspense } from "react";
import { OrderPage } from "@/features/order/OrderPage";

export const metadata: Metadata = { title: "Đơn hàng" };

export default async function Page({ params }: { params: Promise<{ ma: string }> }) {
  const { ma } = await params;
  return (
    <Suspense
      fallback={
        <div className="mx-auto max-w-7xl px-3 pt-4 md:px-8">
          <div role="status" aria-label="Đang tải đơn hàng" className="h-64 animate-pulse rounded-slot bg-line" />
        </div>
      }
    >
      <OrderPage code={ma} />
    </Suspense>
  );
}
