"use client";

import Link from "next/link";
import { ProductCard } from "@/features/catalog/ProductCard";
import { useCatalogData } from "@/features/catalog/useCatalog";
import { listProductsSync } from "@/lib/api/catalog";
import { BoltIcon } from "../Icons";
import { Countdown } from "./Countdown";

export function FlashSale() {
  const { items } = useCatalogData(() => listProductsSync({ flashSaleOnly: true, limit: 12 }));
  if (items.length === 0) return null;

  return (
    <div className="overflow-hidden rounded-slot bg-sale-soft">
      <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-2 bg-sale px-4 py-3 text-shell">
        <div className="flex items-center gap-4">
          <h3 className="flex items-center gap-1.5 font-display text-xl font-bold italic tracking-tight">
            <BoltIcon className="size-6 text-marigold" />
            Flash sale
          </h3>
          <Countdown />
        </div>
        <Link href="/flash-sale" className="text-sm font-semibold hover:underline">
          Xem tất cả
        </Link>
      </div>
      <ul className="scroll-strip flex gap-3 overflow-x-auto p-3 pb-4">
        {items.map((product) => (
          <li key={product.id} className="w-40 shrink-0 sm:w-48">
            <ProductCard product={product} />
          </li>
        ))}
      </ul>
    </div>
  );
}
