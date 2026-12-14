import type { Metadata } from "next";
import { SignInForm } from "@/features/identity/SignInForm";

export const metadata: Metadata = { title: "Đăng nhập" };

export default async function Page({ searchParams }: { searchParams: Promise<{ next?: string | string[] }> }) {
  const { next } = await searchParams;
  return <SignInForm next={Array.isArray(next) ? next[0] : next} />;
}
