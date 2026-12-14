import Link from "next/link";
import { formatVnd } from "@/lib/format";
import type { Category, ProductFacets } from "@/lib/models/catalog";
import {
  AVAILABILITY_LABELS,
  PRICE_RANGES,
  buildListingHref,
  listingSearchParams,
} from "../listing-url";
import type { ListingContext } from "./ListingContext";

interface FilterPanelProps {
  ctx: ListingContext;
  categories: Category[];
  /** The category being browsed (path or facet), if any. */
  category?: Category;
  facets: ProductFacets;
  /** Distinguishes input ids when the panel is rendered twice (sidebar and drawer). */
  idPrefix: string;
}

function FilterGroup({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="border-b border-line py-4 last:border-b-0">
      <h3 className="mb-2 font-display text-base font-bold">{title}</h3>
      {children}
    </section>
  );
}

/** One selectable row: a link, so every filter is shareable and works without JavaScript. */
function Option({ href, selected, label, count }: { href: string; selected: boolean; label: string; count?: number }) {
  return (
    <li>
      <Link
        href={href}
        scroll={false}
        aria-current={selected ? "true" : undefined}
        className={`flex min-h-10 items-center gap-2.5 rounded-tile px-2 text-sm hover:bg-mist ${selected ? "font-semibold text-lagoon" : count === 0 ? "text-ink-soft/60" : "text-ink"}`}
      >
        <span
          aria-hidden="true"
          className={`grid size-4 shrink-0 place-items-center rounded-full border-2 ${selected ? "border-lagoon" : "border-line"}`}
        >
          {selected && <span className="size-2 rounded-full bg-lagoon" />}
        </span>
        <span className="flex-1">{label}</span>
        {count !== undefined && <span className="text-xs text-ink-soft">{count}</span>}
      </Link>
    </li>
  );
}

export function FilterPanel({ ctx, categories, category, facets, idPrefix }: FilterPanelProps) {
  const { basePath, state, categoryInPath } = ctx;
  const href = (patch: Parameters<typeof buildListingHref>[2]) => buildListingHref(basePath, state, patch, categoryInPath);
  const hiddenParams = [...listingSearchParams({ ...state, priceMin: undefined, priceMax: undefined, page: 1 }, categoryInPath)];

  return (
    <div>
      <FilterGroup title={categoryInPath ? "Nhóm sản phẩm" : "Danh mục"}>
        <ul>
          {categoryInPath && category ? (
            <>
              <Option href={href({ sub: undefined })} selected={!state.sub} label="Tất cả" count={Object.values(facets.subcategories).reduce((a, b) => a + b, 0)} />
              {category.children.map((child) => (
                <Option key={child.slug} href={href({ sub: child.slug })} selected={state.sub === child.slug} label={child.name} count={facets.subcategories[child.slug] ?? 0} />
              ))}
            </>
          ) : (
            <>
              <Option href={href({ category: undefined, sub: undefined })} selected={!state.category} label="Tất cả danh mục" count={Object.values(facets.categories).reduce((a, b) => a + b, 0)} />
              {categories.map((c) => (
                <Option key={c.slug} href={href({ category: c.slug, sub: undefined })} selected={state.category === c.slug} label={c.name} count={facets.categories[c.slug] ?? 0} />
              ))}
            </>
          )}
        </ul>
        {!categoryInPath && category && (
          <ul className="ml-6 mt-1 border-l border-line pl-2">
            {category.children.map((child) => (
              <Option key={child.slug} href={href({ sub: child.slug })} selected={state.sub === child.slug} label={child.name} count={facets.subcategories[child.slug] ?? 0} />
            ))}
          </ul>
        )}
      </FilterGroup>

      <FilterGroup title="Khoảng giá">
        <ul>
          {PRICE_RANGES.map((range) => {
            const selected = state.priceMin === range.min && state.priceMax === range.max;
            const label =
              range.min === undefined
                ? `Dưới ${formatVnd(range.max!)}`
                : range.max === undefined
                  ? `Từ ${formatVnd(range.min)} trở lên`
                  : `${formatVnd(range.min)} – ${formatVnd(range.max)}`;
            return (
              <Option
                key={`${range.min}-${range.max}`}
                href={href(selected ? { priceMin: undefined, priceMax: undefined } : { priceMin: range.min, priceMax: range.max })}
                selected={selected}
                label={label}
              />
            );
          })}
        </ul>
        <form action={basePath} method="get" className="mt-3">
          {hiddenParams.map(([name, value]) => (
            <input key={name} type="hidden" name={name} value={value} />
          ))}
          <p className="mb-1.5 text-xs text-ink-soft">Hoặc nhập khoảng giá (₫)</p>
          <div className="flex items-center gap-2">
            <label htmlFor={`${idPrefix}-gia-min`} className="sr-only">Giá thấp nhất</label>
            <input
              id={`${idPrefix}-gia-min`}
              name="gia_min"
              type="number"
              inputMode="numeric"
              min={0}
              step={1000}
              placeholder="Từ"
              defaultValue={state.priceMin}
              className="w-full min-w-0 rounded-tile border border-line px-2.5 py-2 text-sm"
            />
            <span aria-hidden="true" className="text-ink-soft">–</span>
            <label htmlFor={`${idPrefix}-gia-max`} className="sr-only">Giá cao nhất</label>
            <input
              id={`${idPrefix}-gia-max`}
              name="gia_max"
              type="number"
              inputMode="numeric"
              min={0}
              step={1000}
              placeholder="Đến"
              defaultValue={state.priceMax}
              className="w-full min-w-0 rounded-tile border border-line px-2.5 py-2 text-sm"
            />
          </div>
          <button type="submit" className="mt-2 w-full rounded-tile border-2 border-lagoon py-2 text-sm font-semibold text-lagoon hover:bg-lagoon-soft">
            Áp dụng
          </button>
        </form>
      </FilterGroup>

      <FilterGroup title="Tình trạng">
        <ul>
          <Option href={href({ availability: undefined })} selected={!state.availability} label="Tất cả" />
          {(Object.keys(AVAILABILITY_LABELS) as (keyof typeof AVAILABILITY_LABELS)[]).map((key) => (
            <Option key={key} href={href({ availability: key })} selected={state.availability === key} label={AVAILABILITY_LABELS[key]} />
          ))}
        </ul>
      </FilterGroup>
    </div>
  );
}
