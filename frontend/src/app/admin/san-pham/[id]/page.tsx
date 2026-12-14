import type { Metadata } from "next";
import { Suspense } from "react";
import { ProductFormPage } from "@/features/admin/products/ProductFormPage";

export const metadata: Metadata = { title: "Sửa sản phẩm" };

export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return (
    <Suspense>
      <ProductFormPage mode={{ kind: "edit", id }} />
    </Suspense>
  );
}
