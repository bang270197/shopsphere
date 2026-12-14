import { discountPercent, formatVnd } from "@/lib/format";

interface PriceProps {
  price: number;
  salePrice?: number;
  /** "card" is compact; "large" is for the product page. */
  size?: "card" | "large";
}

/** Sale price in red with the struck-through list price and a discount badge. */
export function Price({ price, salePrice, size = "card" }: PriceProps) {
  const onSale = salePrice !== undefined && salePrice < price;
  const current = onSale ? salePrice : price;
  const percent = onSale ? discountPercent(price, salePrice) : 0;
  const big = size === "large";

  return (
    <div className="flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
      <span
        className={`font-display font-bold ${onSale ? "text-sale" : "text-ink"} ${big ? "text-3xl" : "text-lg"}`}
      >
        {formatVnd(current)}
      </span>
      {onSale && (
        <>
          <s className={`text-ink-soft ${big ? "text-base" : "text-xs"}`}>
            <span className="sr-only">Giá gốc </span>
            {formatVnd(price)}
          </s>
          <span className="rounded-sm bg-sale-soft px-1 py-0.5 text-xs font-semibold leading-none text-sale-deep">
            <span className="sr-only">Giảm </span>-{percent}%
          </span>
        </>
      )}
    </div>
  );
}
