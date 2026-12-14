"use client";

import { useCallback, useRef, useState, type ReactNode } from "react";
import { Toast, type ToastData } from "@/components/Toast";
import { addToCart, lineKey, readCart } from "@/features/cart/cartStore";
import { formatSold, formatVnd } from "@/lib/format";
import { STOCK_STATUS_LABEL } from "@/lib/labels/vi";
import { getStockStatus } from "@/lib/stock";
import { useAvailableProduct } from "@/features/order/useMockDb";
import type { Product } from "@/lib/models/catalog";
import { Price } from "../Price";
import {
  clampQuantity,
  findVariant,
  maxQuantity,
  missingOptions,
  resolveOffer,
  variantPriceRange,
  type Selection,
} from "./offer";
import { ProductGallery } from "./ProductGallery";
import { QuantityStepper } from "./QuantityStepper";
import { VariantPicker } from "./VariantPicker";

interface ProductDetailProps {
  product: Product;
  /** Rendered image per product image (see ProductGallery). */
  slides: ReactNode[];
  /** Short list of key specs shown beside the price. */
  highlights: { label: string; value: string }[];
  /** Page sections under the purchase area; kept inside so the mobile bar rests above the footer. */
  children?: ReactNode;
}

const CART_HREF = "/gio-hang";

export function ProductDetail({ product: catalogProduct, slides, highlights, children }: ProductDetailProps) {
  const product = useAvailableProduct(catalogProduct);
  const [selection, setSelection] = useState<Selection>({});
  const [quantity, setQuantity] = useState(1);
  const [activeImage, setActiveImage] = useState(0);
  const [hint, setHint] = useState<{ text: string; error: boolean } | null>(null);
  const [toast, setToast] = useState<ToastData | null>(null);
  const variantsRef = useRef<HTMLDivElement>(null);
  const toastId = useRef(0);

  const hasVariants = (product.variants?.length ?? 0) > 0;
  const offer = resolveOffer(product, selection);
  const status = getStockStatus(offer.stock);
  const soldOut = status === "OUT_OF_STOCK";
  const range = !offer.complete ? variantPriceRange(product) : null;
  const closeToast = useCallback(() => setToast(null), []);

  function selectOption(name: string, value: string) {
    const next = { ...selection, [name]: value };
    const nextOffer = resolveOffer(product, next);
    setSelection(next);
    setQuantity((q) => clampQuantity(q, nextOffer.stock));
    if (nextOffer.imageIndex !== undefined) setActiveImage(nextOffer.imageIndex);
    setHint(null);
  }

  function addToCartClicked() {
    if (soldOut) return;
    if (!offer.complete) {
      const missing = missingOptions(product, selection);
      setHint({ text: `Vui lòng chọn ${missing.join(", ").toLowerCase()} trước khi thêm vào giỏ hàng.`, error: true });
      const group = variantsRef.current;
      group?.scrollIntoView?.({ block: "center", behavior: "smooth" });
      group?.querySelector<HTMLButtonElement>("button:not(:disabled)")?.focus({ preventScroll: true });
      return;
    }
    const variant = findVariant(product, selection);
    const ref = { productId: product.id, ...(variant ? { variantSku: variant.sku } : {}) };
    const inCart = readCart().find((l) => lineKey(l) === lineKey(ref))?.quantity ?? 0;
    const room = offer.stock - inCart;
    if (room <= 0) {
      setHint({ text: `Trong giỏ đã có ${inCart} sản phẩm này, bằng số lượng còn trong kho.`, error: true });
      return;
    }
    const toAdd = Math.min(quantity, room);
    addToCart(ref, toAdd);
    setHint(null);
    toastId.current += 1;
    const label = variant ? `${product.name} (${Object.values(variant.options).join(", ")})` : product.name;
    setToast({
      id: toastId.current,
      title: "Đã thêm vào giỏ hàng",
      detail: `${label} × ${toAdd}${toAdd < quantity ? ". Đã giới hạn theo số lượng còn trong kho." : ""}`,
      action: { label: "Xem giỏ hàng", href: CART_HREF },
    });
  }

  const ctaLabel = soldOut ? STOCK_STATUS_LABEL.OUT_OF_STOCK : "Thêm vào giỏ hàng";
  const cta =
    "grid min-h-12 place-items-center rounded-tile bg-lagoon px-6 text-base font-semibold text-shell hover:bg-lagoon-deep disabled:cursor-not-allowed disabled:bg-line disabled:text-ink-soft";

  return (
    <div>
      <div className="grid gap-6 lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)] lg:gap-10">
        <div className="lg:sticky lg:top-28 lg:self-start">
          <ProductGallery slides={slides} active={activeImage} onActiveChange={setActiveImage} />
        </div>

        <div className="min-w-0">
          <h1 className="font-display text-2xl font-bold leading-tight tracking-tight md:text-3xl">{product.name}</h1>
          <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-ink-soft">
            <span>
              Thương hiệu: <span className="font-medium text-ink">{product.brand}</span>
            </span>
            <span>Đã bán {formatSold(product.soldCount)}</span>
          </div>

          {product.shortDescription && <p className="mt-3 max-w-[62ch] whitespace-pre-line text-sm leading-6">{product.shortDescription}</p>}
          <div className="mt-4 rounded-tile bg-shell p-4 ring-1 ring-line">
            <div className="flex flex-wrap items-baseline gap-x-2">
              {range && <span className="text-sm text-ink-soft">Từ</span>}
              <Price price={offer.price} salePrice={offer.salePrice} size="large" />
            </div>
            {range && <p className="mt-1 text-xs text-ink-soft">Giá thay đổi theo phân loại, đến {formatVnd(range.max)}</p>}
            <dl className="mt-3 flex flex-wrap items-center gap-x-6 gap-y-1.5 border-t border-line pt-3 text-sm">
              <div className="flex gap-1.5">
                <dt className="text-ink-soft">Mã SKU:</dt>
                <dd data-testid="sku" className="font-medium">{offer.sku}</dd>
              </div>
              <div className="flex items-center gap-1.5">
                <dt className="sr-only">Tình trạng</dt>
                <dd data-testid="stock-status" className={`inline-flex items-center gap-1.5 font-semibold ${status === "OUT_OF_STOCK" ? "text-sale-deep" : status === "LOW_STOCK" ? "text-amber-deep" : "text-green-deep"}`}>
                  <span aria-hidden="true" className={`size-2 rounded-full ${status === "OUT_OF_STOCK" ? "bg-sale" : status === "LOW_STOCK" ? "bg-marigold" : "bg-green-deep"}`} />
                  {STOCK_STATUS_LABEL[status]}
                  {status === "LOW_STOCK" && <span className="font-normal">(chỉ còn {offer.stock} sản phẩm)</span>}
                </dd>
              </div>
            </dl>
          </div>

          {highlights.length > 0 && (
            <ul className="mt-4 space-y-1.5 text-sm">
              {highlights.map((h) => (
                <li key={h.label} className="flex gap-2">
                  <span aria-hidden="true" className="mt-2 size-1.5 shrink-0 rounded-full bg-marigold" />
                  <span>
                    <span className="text-ink-soft">{h.label}:</span> {h.value}
                  </span>
                </li>
              ))}
            </ul>
          )}

          {hasVariants && (
            <div ref={variantsRef} className="mt-5">
              <VariantPicker product={product} selection={selection} onSelect={selectOption} />
              <p role={hint?.error ? "alert" : undefined} className={`mt-3 text-sm ${hint?.error ? "font-medium text-sale-deep" : "text-ink-soft"}`}>
                {hint?.text ?? (offer.complete ? "" : "Chọn phân loại để xem giá và tình trạng chính xác.")}
              </p>
            </div>
          )}

          <div className="mt-5 flex flex-wrap items-center gap-4">
            <span className="text-sm font-semibold">Số lượng</span>
            <QuantityStepper value={quantity} stock={offer.stock} onChange={setQuantity} />
            {!soldOut && offer.stock > maxQuantity(offer.stock) && <span className="text-xs text-ink-soft">Tối đa {maxQuantity(offer.stock)} mỗi lần</span>}
          </div>
          {!hasVariants && hint && (
            <p role="alert" className="mt-3 text-sm font-medium text-sale-deep">
              {hint.text}
            </p>
          )}

          <button type="button" disabled={soldOut} onClick={addToCartClicked} className={`${cta} mt-5 hidden w-full md:grid`}>
            {ctaLabel}
          </button>
        </div>
      </div>

      {children}

      <div className="sticky bottom-0 z-30 -mx-3 mt-6 flex items-center gap-3 border-t border-line bg-shell px-3 py-2.5 shadow-[0_-4px_12px_rgb(20_33_61/0.08)] md:hidden">
        <div className="min-w-0 flex-1" aria-label="Giá hiện tại">
          <p className={`truncate font-display text-lg font-bold leading-tight ${offer.salePrice !== undefined && offer.salePrice < offer.price ? "text-sale" : "text-ink"}`}>
            {range && <span className="mr-1 text-xs font-normal text-ink-soft">Từ</span>}
            {formatVnd(offer.salePrice ?? offer.price)}
          </p>
          {offer.salePrice !== undefined && offer.salePrice < offer.price && <s className="text-xs text-ink-soft">{formatVnd(offer.price)}</s>}
        </div>
        <button type="button" disabled={soldOut} onClick={addToCartClicked} className={`${cta} shrink-0`}>
          {ctaLabel}
        </button>
      </div>

      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}
