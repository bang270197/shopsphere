import type { ListingState } from "../listing-url";
import { ListingBody } from "./ListingBody";

interface ProductListingProps {
  basePath: string;
  state: ListingState;
  /** Set on category pages: the category comes from the path. */
  pageCategorySlug?: string;
}

/**
 * Shared product listing for category pages and search: header, filters, sort, grid, load more. The page only passes
 * the URL's state; `ListingBody` reads the catalog (seed on the server, saved catalog after hydration).
 */
export function ProductListing({ basePath, state, pageCategorySlug }: ProductListingProps) {
  return <ListingBody basePath={basePath} state={state} pageCategorySlug={pageCategorySlug} />;
}
