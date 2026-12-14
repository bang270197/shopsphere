import type { Metadata } from "next";
import { ProductListing } from "@/features/catalog/listing/ProductListing";
import { parseListingParams, type RawParams } from "@/features/catalog/listing-url";

type Props = { searchParams: Promise<RawParams> };

export async function generateMetadata({ searchParams }: Props): Promise<Metadata> {
  const { q } = parseListingParams(await searchParams);
  return { title: q ? `Tìm kiếm: ${q}` : "Tìm kiếm" };
}

export default async function SearchPage({ searchParams }: Props) {
  const state = parseListingParams(await searchParams);
  return <ProductListing basePath="/tim-kiem" state={state} />;
}
