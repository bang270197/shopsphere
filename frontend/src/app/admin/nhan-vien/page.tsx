import type { Metadata } from "next";
import { Suspense } from "react";
import { StaffListPage } from "@/features/admin/staff/StaffListPage";

export const metadata: Metadata = { title: "Nhân viên & phân quyền" };

export default function Page() {
  return (
    <Suspense>
      <StaffListPage />
    </Suspense>
  );
}
