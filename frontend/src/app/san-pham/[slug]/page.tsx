import type { Metadata } from "next";
import { ProductPageView } from "@/features/catalog/detail/ProductPageView";
import { getProductBySlug } from "@/lib/api";

type Props = { params: Promise<{ slug: string }> };

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const product = await getProductBySlug((await params).slug);
  return { title: product?.name ?? "Sản phẩm", description: product?.shortDescription ?? product?.description };
}

/**
 * The server only knows the seed catalog, so it cannot tell a product staff created, renamed or hid from a wrong URL:
 * the page always renders the client view, which shows the product, a skeleton while the browser's catalog is loading,
 * or the not-found view.
 */
export default async function ProductPage({ params }: Props) {
  const slug = (await params).slug;
  return <ProductPageView slug={slug} />;
}
