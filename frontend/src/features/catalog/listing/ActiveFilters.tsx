import Link from "next/link";
import { CloseIcon } from "@/components/Icons";
import { formatVnd } from "@/lib/format";
import type { Category } from "@/lib/models/catalog";
import { AVAILABILITY_LABELS, buildListingHref, type ListingState } from "../listing-url";
import type { ListingContext } from "./ListingContext";

interface Chip {
  key: string;
  label: string;
  patch: Partial<Record<keyof ListingState, undefined>>;
}

/** Filters currently applied, as chips. Excludes the free-text query and the path category. */
export function activeChips(state: ListingState, category: Category | undefined, categoryInPath: boolean): Chip[] {
  const chips: Chip[] = [];
  if (state.category && !categoryInPath && category) {
    chips.push({ key: "category", label: category.name, patch: { category: undefined, sub: undefined } });
  }
  const subName = category?.children.find((c) => c.slug === state.sub)?.name;
  if (state.sub && subName) chips.push({ key: "sub", label: subName, patch: { sub: undefined } });
  if (state.priceMin !== undefined || state.priceMax !== undefined) {
    const label =
      state.priceMin !== undefined && state.priceMax !== undefined
        ? `${formatVnd(state.priceMin)} đến ${formatVnd(state.priceMax)}`
        : state.priceMin !== undefined
          ? `Từ ${formatVnd(state.priceMin)}`
          : `Đến ${formatVnd(state.priceMax!)}`;
    chips.push({ key: "price", label, patch: { priceMin: undefined, priceMax: undefined } });
  }
  if (state.availability) chips.push({ key: "availability", label: AVAILABILITY_LABELS[state.availability], patch: { availability: undefined } });
  return chips;
}

export function ActiveFilters({ ctx, chips }: { ctx: ListingContext; chips: Chip[] }) {
  if (chips.length === 0) return null;
  const { basePath, state, categoryInPath } = ctx;
  const clear = buildListingHref(
    basePath,
    { ...state, category: undefined, sub: undefined, priceMin: undefined, priceMax: undefined, availability: undefined },
    {},
    categoryInPath,
  );
  return (
    <ul aria-label="Bộ lọc đang áp dụng" className="flex flex-wrap items-center gap-2">
      {chips.map((chip) => (
        <li key={chip.key}>
          <Link
            href={buildListingHref(basePath, state, chip.patch, categoryInPath)}
            scroll={false}
            aria-label={`Bỏ lọc ${chip.label}`}
            className="flex min-h-9 items-center gap-1.5 rounded-full bg-lagoon-soft py-1 pl-3 pr-2 text-sm font-medium text-lagoon-deep hover:bg-lagoon hover:text-shell"
          >
            {chip.label}
            <CloseIcon className="size-4" />
          </Link>
        </li>
      ))}
      <li>
        <Link href={clear} scroll={false} className="inline-flex min-h-9 items-center px-2 text-sm font-semibold text-sale hover:underline">
          Xóa bộ lọc
        </Link>
      </li>
    </ul>
  );
}
