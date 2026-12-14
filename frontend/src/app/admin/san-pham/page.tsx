import type { Metadata } from "next";
import { Suspense } from "react";
import { ProductListPage } from "@/features/admin/products/ProductListPage";

export const metadata: Metadata = { title: "Sản phẩm" };

export default function Page() {
  return (
    <Suspense>
      <ProductListPage />
    </Suspense>
  );
}
