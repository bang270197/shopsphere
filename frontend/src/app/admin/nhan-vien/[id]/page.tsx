import type { Metadata } from "next";
import { Suspense } from "react";
import { StaffAccountPage } from "@/features/admin/staff/StaffAccountPage";

export const metadata: Metadata = { title: "Thông tin tài khoản" };

export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return (
    <Suspense>
      <StaffAccountPage id={id} />
    </Suspense>
  );
}
