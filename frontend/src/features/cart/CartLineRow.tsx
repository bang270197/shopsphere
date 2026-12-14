"use client";

import Link from "next/link";
import { TrashIcon } from "@/components/Icons";
import { formatVnd } from "@/lib/format";
import { STOCK_STATUS_LABEL, stockLimitMessage } from "@/lib/labels/vi";
import { getStockStatus } from "@/lib/stock";
import { MAX_LINE_QUANTITY } from "./cartStore";
import { Price } from "../catalog/Price";
import { ProductArt } from "../catalog/ProductArt";
import { QuantityStepper } from "../catalog/detail/QuantityStepper";
import type { LineIssue, ResolvedLine } from "./cartLines";

/** Desktop column template shared by the header row and every line. */
export const CART_COLUMNS = "md:grid-cols-[6rem_minmax(0,1fr)_9rem_9rem_8rem_2.5rem]";

const ISSUE_MESSAGE: Record<LineIssue, string> = {
  OUT_OF_STOCK: "Không được tính vào tạm tính. Hãy xóa khỏi giỏ hàng để tiếp tục thanh toán.",
  VARIANT_NOT_FOUND: "Phân loại này không còn được bán và không được tính vào tạm tính. Hãy xóa khỏi giỏ hàng hoặc chọn phân loại khác ở trang sản phẩm.",
  PRODUCT_NOT_FOUND: "Sản phẩm này không còn được bán và không được tính vào tạm tính. Hãy xóa khỏi giỏ hàng để tiếp tục thanh toán.",
};

export const MISSING_PRODUCT_NAME = "Sản phẩm không còn trong danh mục";

export function lineName(line: ResolvedLine): string {
  return line.product?.name ?? MISSING_PRODUCT_NAME;
}

/** e.g. "Màu sắc: Xanh đen · Dung lượng: 256GB". */
export function variantLabel(line: ResolvedLine): string | undefined {
  return line.variant ? Object.entries(line.variant.options).map(([k, v]) => `${k}: ${v}`).join(" · ") : undefined;
}

interface CartLineRowProps {
  line: ResolvedLine;
  onQuantity: (line: ResolvedLine, quantity: number) => void;
  onRemove: (line: ResolvedLine) => void;
}

export function CartLineRow({ line, onQuantity, onRemove }: CartLineRowProps) {
  const { product, variant, issue } = line;
  const name = lineName(line);
  const unavailable = issue !== undefined;
  const sku = variant?.sku ?? product?.sku;
  const options = variantLabel(line);
  const atLimit = !unavailable && line.quantity >= line.available && line.available <= MAX_LINE_QUANTITY;
  const lowStock = !unavailable && !atLimit && getStockStatus(line.available) === "LOW_STOCK";
  const muted = unavailable ? "opacity-60" : "";
  const imageIndex = variant?.imageIndex ?? 0;

  return (
    <li
      data-testid="cart-line"
      data-unavailable={unavailable || undefined}
      className={`grid grid-cols-[4.5rem_minmax(0,1fr)_auto] items-start gap-x-3 gap-y-2 p-3 md:items-center md:gap-x-4 md:p-4 ${CART_COLUMNS} ${unavailable ? "bg-mist" : ""}`}
    >
      <div className={`col-start-1 row-span-2 row-start-1 overflow-hidden rounded-tile ring-1 ring-line md:row-span-1 ${unavailable ? "grayscale" : ""} ${muted}`}>
        {product ? (
          <ProductArt product={product} index={imageIndex} sizes="96px" />
        ) : (
          <div aria-hidden="true" className="grid aspect-square place-items-center bg-line text-xs text-ink-soft">?</div>
        )}
      </div>

      <div className="col-start-2 row-start-1 min-w-0 md:col-start-2">
        <h3 className={`line-clamp-3 text-sm font-medium leading-5 md:text-base ${unavailable ? "text-ink-soft" : ""}`}>
          {product ? (
            <Link href={`/san-pham/${product.slug}`} className="hover:text-lagoon hover:underline">
              {name}
            </Link>
          ) : (
            name
          )}
        </h3>
        {options && <p className="mt-0.5 text-xs text-ink-soft md:text-sm">{options}</p>}
        {sku && <p className="mt-0.5 text-xs text-ink-soft">Mã SKU: {sku}</p>}
        {issue && (
          <p className="mt-2 rounded-tile bg-sale-soft px-2.5 py-2 text-xs font-medium leading-5 text-sale-deep">
            {issue === "OUT_OF_STOCK" && <span className="mr-1.5 rounded-sm bg-sale-deep px-1.5 py-0.5 font-semibold text-shell">{STOCK_STATUS_LABEL.OUT_OF_STOCK}</span>}
            {ISSUE_MESSAGE[issue]}
          </p>
        )}
        {lowStock && <p className="mt-1 text-xs font-semibold text-amber-deep">{STOCK_STATUS_LABEL.LOW_STOCK}</p>}
      </div>

      <button
        type="button"
        onClick={() => onRemove(line)}
        aria-label={`Xóa ${name} khỏi giỏ hàng`}
        className="col-start-3 row-start-1 -mr-1 -mt-1 grid size-10 place-items-center rounded-full text-ink-soft hover:bg-sale-soft hover:text-sale-deep md:col-start-6 md:m-0"
      >
        <TrashIcon />
      </button>

      <div className={`col-span-2 col-start-2 row-start-2 md:col-span-1 md:col-start-3 md:row-start-1 md:text-right md:[&>div]:justify-end ${muted}`}>
        {line.unitPrice !== undefined && line.price !== undefined ? (
          <>
            <span className="sr-only">Đơn giá </span>
            <Price price={line.price} salePrice={line.salePrice} />
          </>
        ) : (
          <span className="text-sm text-ink-soft">Không có giá</span>
        )}
      </div>

      <div className="col-span-2 col-start-1 row-start-3 md:col-span-1 md:col-start-4 md:row-start-1 md:flex md:flex-col md:items-center">
        {unavailable ? (
          <span className="text-sm text-ink-soft">Không thể mua</span>
        ) : (
          <>
            <QuantityStepper
              compact
              label={`Số lượng: ${name}`}
              value={line.quantity}
              stock={line.available}
              max={MAX_LINE_QUANTITY}
              onChange={(q) => onQuantity(line, q)}
            />
            <p aria-live="polite" className="min-h-4 text-xs font-semibold text-amber-deep md:text-center">
              {atLimit ? `${stockLimitMessage(line.available)}${line.adjusted ? ". Số lượng đã được điều chỉnh." : ""}` : ""}
            </p>
          </>
        )}
      </div>

      <p className="col-start-3 row-start-3 self-start text-right md:self-center font-display text-lg font-bold leading-10 md:col-start-5 md:row-start-1 md:leading-normal">
        {unavailable ? (
          <span className="font-sans text-sm font-normal text-ink-soft">
            <span className="sr-only">Thành tiền: không tính</span>
            <span aria-hidden="true">—</span>
          </span>
        ) : (
          <>
            <span className="sr-only">Thành tiền </span>
            {formatVnd(line.lineTotal)}
          </>
        )}
      </p>
    </li>
  );
}
