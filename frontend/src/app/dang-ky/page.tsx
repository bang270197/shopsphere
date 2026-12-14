import type { Metadata } from "next";
import { SignUpForm } from "@/features/identity/SignUpForm";

export const metadata: Metadata = { title: "Đăng ký" };

export default async function Page({ searchParams }: { searchParams: Promise<{ next?: string | string[] }> }) {
  const { next } = await searchParams;
  return <SignUpForm next={Array.isArray(next) ? next[0] : next} />;
}
