import type { Metadata } from "next";
import { Suspense } from "react";
import { InventoryPage } from "@/features/admin/inventory/InventoryPage";

export const metadata: Metadata = { title: "Tồn kho" };

export default function Page() {
  return (
    <Suspense>
      <InventoryPage />
    </Suspense>
  );
}
