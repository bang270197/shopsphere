import type { Metadata } from "next";
import { StaffSignInForm } from "@/features/admin/StaffSignInForm";

export const metadata: Metadata = { title: "Đăng nhập quản trị" };

type Param = string | string[] | undefined;
const first = (value: Param) => (Array.isArray(value) ? value[0] : value);

export default async function Page({ searchParams }: { searchParams: Promise<{ next?: Param; "ly-do"?: Param }> }) {
  const params = await searchParams;
  return <StaffSignInForm next={first(params.next)} reason={first(params["ly-do"])} />;
}
