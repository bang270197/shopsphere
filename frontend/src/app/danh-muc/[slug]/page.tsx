import type { Metadata } from "next";
import { ProductListing } from "@/features/catalog/listing/ProductListing";
import { parseListingParams, type RawParams } from "@/features/catalog/listing-url";
import { getCategoryBySlug } from "@/lib/api";

type Props = { params: Promise<{ slug: string }>; searchParams: Promise<RawParams> };

export async function generateMetadata({ params }: Pick<Props, "params">): Promise<Metadata> {
  const category = await getCategoryBySlug((await params).slug);
  return { title: category?.name ?? "Danh mục" };
}

/**
 * The server only knows the seed catalog, so it cannot tell a category staff just created from a wrong URL: the page
 * always renders the listing, which shows the not-found view in the browser when the saved catalog has no such category.
 */
export default async function CategoryPage({ params, searchParams }: Props) {
  const slug = (await params).slug;
  const state = parseListingParams(await searchParams);
  return <ProductListing basePath={`/danh-muc/${slug}`} state={state} pageCategorySlug={slug} />;
}
