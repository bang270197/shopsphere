"use client";

import Link from "next/link";
import { formatSold } from "@/lib/format";
import type { Product } from "@/lib/models/catalog";
import { Price } from "./Price";
import { ProductArt } from "./ProductArt";
import { STOCK_STATUS_LABEL } from "@/lib/labels/vi";
import { getStockStatus } from "@/lib/stock";
import { useAvailableProduct } from "@/features/order/useMockDb";

export function ProductCard({ product: catalogProduct }: { product: Product }) {
  // Reservation-aware stock: the status and "sắp hết hàng" follow what can actually be bought.
  const product = useAvailableProduct(catalogProduct);
  const { flashSale } = product;
  const status = getStockStatus(product.stock);
  const soldOut = status === "OUT_OF_STOCK";
  const lowStock = status === "LOW_STOCK";

  return (
    <article className={`group relative flex h-full flex-col overflow-hidden rounded-tile border border-line bg-shell transition-shadow ${soldOut ? "opacity-60 grayscale" : ""} focus-within:shadow-md hover:shadow-md`}>
      <ProductArt product={product} />
      <div className="flex flex-1 flex-col gap-1.5 p-3">
        <h3 className="line-clamp-2 min-h-[2.5rem] text-sm leading-5 text-ink">
          <Link href={`/san-pham/${product.slug}`} className="after:absolute after:inset-0 after:content-['']">
            {product.name}
          </Link>
        </h3>
        <Price price={product.price} salePrice={product.salePrice} />
        {flashSale ? (
          <FlashProgress sold={flashSale.sold} quota={flashSale.quota} />
        ) : (
          <div className="mt-auto flex items-center justify-end gap-2 pt-1">
            <span className="text-xs text-ink-soft">Đã bán {formatSold(product.soldCount)}</span>
          </div>
        )}
        {soldOut && <p className="text-xs font-semibold text-ink-soft">{STOCK_STATUS_LABEL.OUT_OF_STOCK}</p>}
        {lowStock && <p className="text-xs font-semibold text-amber-deep">{STOCK_STATUS_LABEL.LOW_STOCK}</p>}
      </div>
    </article>
  );
}

function FlashProgress({ sold, quota }: { sold: number; quota: number }) {
  const percent = Math.min(100, Math.round((sold / quota) * 100));
  return (
    <div className="mt-auto pt-1">
      <div
        role="progressbar"
        aria-label="Tỷ lệ đã bán trong khung giờ"
        aria-valuemin={0}
        aria-valuemax={quota}
        aria-valuenow={sold}
        className="h-1.5 overflow-hidden rounded-full bg-sale-soft"
      >
        <div className="h-full rounded-full bg-sale" style={{ width: `${percent}%` }} />
      </div>
      <p className="mt-1 text-xs font-medium text-sale-deep">
        {percent >= 80 ? "Sắp cháy hàng" : `Đã bán ${sold}/${quota}`}
      </p>
    </div>
  );
}
