import { Price } from "@/features/catalog/Price";
import { SnapshotArt } from "@/features/order/SnapshotArt";
import { formatVnd } from "@/lib/format";
import type { PricedLine } from "@/lib/models/order";

const COLUMNS = "xl:grid-cols-[3.5rem_minmax(0,1fr)_8.5rem_3rem_6.5rem]";

/**
 * The order's lines as stored (SKU, option, unit price at order time, quantity, line total). Unlike the storefront list it
 * switches to columns by the width of the page beside the admin sidebar (xl), not by the window, so tablets stack the row.
 */
export function AdminLineList({ lines }: { lines: PricedLine[] }) {
  return (
    <div>
      <div aria-hidden="true" className={`hidden gap-x-4 border-b border-line px-5 py-2 text-xs font-semibold text-ink-soft xl:grid ${COLUMNS}`}>
        <span />
        <span>Sản phẩm</span>
        <span className="text-right">Đơn giá khi đặt</span>
        <span className="text-center">SL</span>
        <span className="text-right">Thành tiền</span>
      </div>
      <ul className="divide-y divide-line">
        {lines.map((line) => {
          const options = Object.entries(line.options).map(([k, v]) => `${k}: ${v}`).join(" · ");
          return (
            <li key={`${line.productId}${line.variantSku ?? ""}`} data-testid="order-line" className={`grid grid-cols-[3.5rem_minmax(0,1fr)_auto] items-center gap-x-4 gap-y-1 px-4 py-3 md:px-5 ${COLUMNS}`}>
              <div className="overflow-hidden rounded-tile ring-1 ring-line">
                <SnapshotArt thumbnail={line.thumbnail} sizes="56px" />
              </div>
              <div className="min-w-0">
                <p className="text-sm font-medium">{line.name}</p>
                {options && <p className="mt-0.5 text-xs text-ink-soft">{options}</p>}
                <p className="mt-0.5 text-xs text-ink-soft">Mã SKU: {line.sku}</p>
              </div>
              <p className="col-start-3 row-start-1 text-right font-display text-base font-bold tabular-nums xl:col-start-5">
                <span className="sr-only">Thành tiền </span>
                {formatVnd(line.lineTotal)}
              </p>
              <div className="col-start-2 col-end-4 flex items-center gap-3 text-sm xl:contents">
                <div className="xl:col-start-3 xl:row-start-1 xl:text-right xl:[&>div]:justify-end">
                  <span className="sr-only">Đơn giá </span>
                  <Price price={line.listPrice} salePrice={line.salePriceApplied} />
                </div>
                <p className="text-ink-soft xl:col-start-4 xl:row-start-1 xl:text-center">
                  <span className="sr-only">Số lượng </span>× {line.quantity}
                </p>
              </div>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
