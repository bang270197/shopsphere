import type { Metadata } from "next";
import { GatewayPage } from "@/features/payment/GatewayPage";

export const metadata: Metadata = { title: "Cổng thanh toán mô phỏng", robots: { index: false } };

export default async function Page({ params }: { params: Promise<{ ma: string }> }) {
  const { ma } = await params;
  return <GatewayPage code={ma} />;
}
