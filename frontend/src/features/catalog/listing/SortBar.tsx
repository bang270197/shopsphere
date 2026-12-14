import Link from "next/link";
import type { ProductSort } from "@/lib/models/catalog";
import { SORT_LABELS, buildListingHref } from "../listing-url";
import type { ListingContext } from "./ListingContext";

const ORDER: ProductSort[] = ["popular", "newest", "price-asc", "price-desc"];

/** Sort choices as a scrollable pill row; each is a link so the order is part of the URL. */
export function SortBar({ ctx }: { ctx: ListingContext }) {
  const { basePath, state, categoryInPath } = ctx;
  return (
    <nav aria-label="Sắp xếp" className="flex min-w-0 items-center gap-2">
      <span className="hidden shrink-0 text-sm text-ink-soft sm:inline">Sắp xếp theo</span>
      <ul className="scroll-strip -mx-1 flex min-w-0 gap-2 overflow-x-auto px-1 py-1">
        {ORDER.map((sort) => {
          const selected = state.sort === sort;
          return (
            <li key={sort} className="shrink-0">
              <Link
                href={buildListingHref(basePath, state, { sort }, categoryInPath)}
                scroll={false}
                aria-current={selected ? "true" : undefined}
                className={`flex min-h-10 items-center rounded-full border px-4 text-sm font-medium ${selected ? "border-lagoon bg-lagoon text-shell" : "border-line bg-shell text-ink hover:border-lagoon hover:text-lagoon"}`}
              >
                {SORT_LABELS[sort]}
              </Link>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
