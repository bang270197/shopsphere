import type { ListingState } from "../listing-url";

/** What every listing sub-component needs to build links: the route and the current URL state. */
export interface ListingContext {
  basePath: string;
  state: ListingState;
  /** True on category pages, where the category lives in the path rather than the query. */
  categoryInPath: boolean;
}
