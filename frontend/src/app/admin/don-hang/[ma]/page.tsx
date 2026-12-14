import type { Metadata } from "next";
import { Suspense } from "react";
import { AdminOrderDetailPage } from "@/features/admin/orders/AdminOrderDetailPage";

export const metadata: Metadata = { title: "Chi tiết đơn hàng" };

export default async function Page({ params }: { params: Promise<{ ma: string }> }) {
  const { ma } = await params;
  return (
    <Suspense>
      <AdminOrderDetailPage code={ma} />
    </Suspense>
  );
}
