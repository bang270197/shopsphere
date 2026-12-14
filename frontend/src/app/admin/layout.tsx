import type { Metadata } from "next";
import { AdminFrame } from "@/features/admin/AdminFrame";

export const metadata: Metadata = { title: { default: "Quản trị", template: "%s | Quản trị ShopSphere" }, robots: { index: false, follow: false } };

export default function Layout({ children }: { children: React.ReactNode }) {
  return <AdminFrame>{children}</AdminFrame>;
}
