import type { Metadata } from "next";
import { Suspense } from "react";
import { FulfilmentPage } from "@/features/admin/fulfilment/FulfilmentPage";

export const metadata: Metadata = { title: "Xử lý giao hàng" };

export default function Page() {
  return (
    <Suspense>
      <FulfilmentPage />
    </Suspense>
  );
}
