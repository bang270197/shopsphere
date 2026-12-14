import { SnapshotArt } from "@/features/order/SnapshotArt";
import { INVENTORY_ADMIN } from "@/lib/labels/admin";
import type { AdminInventoryRow } from "@/lib/models/admin";

/** The variant's options as small chips ("Màu sắc: Đen"); nothing for a product without variants. */
export function OptionChips({ options }: { options: Record<string, string> }) {
  const entries = Object.entries(options);
  if (entries.length === 0) return null;
  return (
    <ul className="mt-1 flex flex-wrap gap-1">
      {entries.map(([name, value]) => (
        <li key={name} className="rounded-full bg-lagoon-soft px-2 py-0.5 text-xs font-semibold text-lagoon-deep">
          {name}: {value}
        </li>
      ))}
    </ul>
  );
}

/** Thumbnail, name, SKU and variant options of one stock line. */
export function SkuIdentity({ row }: { row: Pick<AdminInventoryRow, "thumbnail" | "productName" | "sku" | "options" | "listed"> }) {
  return (
    <div className="flex min-w-0 items-center gap-3">
      <div className={`relative size-12 shrink-0 overflow-hidden rounded-tile ring-1 ring-line ${row.listed ? "" : "opacity-60 grayscale"}`}>
        <SnapshotArt thumbnail={row.thumbnail} sizes="48px" />
      </div>
      <div className="min-w-0">
        <p className="truncate font-semibold" title={row.productName}>
          {row.productName}
          {!row.listed && <span className="ml-2 rounded-full bg-slate-soft px-2 py-0.5 text-xs font-semibold text-slate-deep">{INVENTORY_ADMIN.hiddenProduct}</span>}
        </p>
        <p className="truncate text-xs text-ink-soft">{INVENTORY_ADMIN.skuLine(row.sku)}</p>
        <OptionChips options={row.options} />
      </div>
    </div>
  );
}
