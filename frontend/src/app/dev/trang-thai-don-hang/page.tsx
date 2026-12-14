import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { StateGallery } from "@/features/order/StateGallery";
import { devToolsEnabled } from "@/lib/api/adapterMode";

export const metadata: Metadata = { title: "Thư viện trạng thái đơn hàng (dev)", robots: { index: false, follow: false } };

/** Developer-only: a production build answers 404, so the fixtures and the page are unreachable there. */
export default function Page() {
  if (!devToolsEnabled()) notFound();
  return <StateGallery />;
}
