import type { Metadata } from "next";
import { CategoryManagerPage } from "@/features/admin/categories/CategoryManagerPage";

export const metadata: Metadata = { title: "Danh mục" };

export default function Page() {
  return <CategoryManagerPage />;
}
