import { notFound } from "next/navigation";
import { UnderConstruction } from "@/components/UnderConstruction";
import { SUPPORT_PAGES } from "@/lib/support-pages";

export function generateStaticParams() {
  return Object.keys(SUPPORT_PAGES).map((slug) => ({ slug }));
}

export default async function SupportPage({ params }: { params: Promise<{ slug: string }> }) {
  const title = SUPPORT_PAGES[(await params).slug];
  if (!title) notFound();
  return <UnderConstruction title={title} />;
}
