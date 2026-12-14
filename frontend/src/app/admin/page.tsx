import type { Metadata } from "next";
import { DashboardPage } from "@/features/admin/DashboardPage";

export const metadata: Metadata = { title: "Tổng quan" };

export default function Page() {
  return <DashboardPage />;
}
