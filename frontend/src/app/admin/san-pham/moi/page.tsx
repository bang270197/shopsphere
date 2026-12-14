import type { Metadata } from "next";
import { Suspense } from "react";
import { ProductFormPage } from "@/features/admin/products/ProductFormPage";

export const metadata: Metadata = { title: "Thêm sản phẩm" };

export default function Page() {
  return (
    <Suspense>
      <ProductFormPage mode={{ kind: "create" }} />
    </Suspense>
  );
}
