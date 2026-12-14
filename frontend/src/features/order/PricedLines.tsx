import Link from "next/link";
import { Price } from "@/features/catalog/Price";
import { formatVnd } from "@/lib/format";
import type { PricedLine } from "@/lib/models/order";
import { SnapshotArt } from "./SnapshotArt";

function optionsText(line: PricedLine): string | undefined {
  const entries = Object.entries(line.options);
  return entries.length ? entries.map(([k, v]) => `${k}: ${v}`).join(" · ") : undefined;
}

/** Columns on desktop: picture, product, unit price at the time of ordering, quantity, line total. Phones stack the row. */
const COLUMNS = "md:grid-cols-[4rem_minmax(0,1fr)_9.5rem_3.5rem_7rem]";

interface PricedLineListProps {
  lines: PricedLine[];
  /** Live product page for a line, when that product still exists. Without it (or for a line it omits) the name is plain text. */
  productHref?: (line: PricedLine) => string | undefined;
  /** Adds the column header row on desktop (the placed order's table). */
  columnHeaders?: boolean;
}

/**
 * Read-only priced lines (unit price, quantity, line total): the checkout review and the stored order snapshot share it.
 * Everything comes from the line as it was priced; `productHref` is the only live lookup and only decides a link.
 */
export function PricedLineList({ lines, productHref, columnHeaders = false }: PricedLineListProps) {
  return (
    <div>
      {columnHeaders && (
        <div aria-hidden="true" className={`hidden gap-x-5 border-b border-line px-4 py-2 text-xs font-semibold text-ink-soft md:grid ${COLUMNS}`}>
          <span />
          <span>Sản phẩm</span>
          <span className="text-right">Đơn giá khi đặt</span>
          <span className="text-center">Số lượng</span>
          <span className="text-right">Thành tiền</span>
        </div>
      )}
      <ul className="divide-y divide-line">
        {lines.map((line) => {
          const href = productHref?.(line);
          const options = optionsText(line);
          return (
            <li key={`${line.productId}${line.variantSku ?? ""}`} data-testid="order-line" className={`grid grid-cols-[4rem_minmax(0,1fr)] gap-x-3 gap-y-2 p-3 md:items-center md:gap-x-5 md:p-4 ${COLUMNS}`}>
              <div className="row-span-2 self-start overflow-hidden rounded-tile ring-1 ring-line md:row-span-1 md:self-center">
                <SnapshotArt thumbnail={line.thumbnail} sizes="64px" />
              </div>
              <div className="min-w-0">
                <p className="line-clamp-2 text-sm font-medium md:text-base">
                  {href ? (
                    <Link href={href} className="hover:text-lagoon hover:underline">
                      {line.name}
                    </Link>
                  ) : (
                    line.name
                  )}
                </p>
                {options && <p className="mt-0.5 text-xs text-ink-soft md:text-sm">{options}</p>}
                <p className="mt-0.5 text-xs text-ink-soft">Mã SKU: {line.sku}</p>
              </div>
              <div className="grid grid-cols-[1fr_auto] items-end gap-x-3 max-md:col-start-2 md:contents">
                <div className="md:text-right md:[&>div]:justify-end">
                  <span className="sr-only">Đơn giá </span>
                  <Price price={line.listPrice} salePrice={line.salePriceApplied} />
                </div>
                <p className="text-xs text-ink-soft max-md:col-start-1 md:text-center md:text-sm">
                  <span className="sr-only">Số lượng </span>× {line.quantity}
                </p>
                <p className="font-display text-lg font-bold max-md:col-start-2 max-md:row-span-2 max-md:row-start-1 md:min-w-28 md:text-right">
                  <span className="sr-only">Thành tiền </span>
                  <span data-testid="order-line-total">{formatVnd(line.lineTotal)}</span>
                </p>
              </div>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
