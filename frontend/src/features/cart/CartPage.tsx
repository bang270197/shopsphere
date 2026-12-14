"use client";

import { useCallback, useEffect, useRef, useState, useSyncExternalStore, type ReactNode } from "react";
import { Breadcrumb } from "@/components/Breadcrumb";
import { Toast, type ToastData } from "@/components/Toast";
import { CartEmpty } from "./CartEmpty";
import { CART_COLUMNS, CartLineRow, lineName, variantLabel } from "./CartLineRow";
import { CartSkeleton } from "./CartSkeleton";
import { CartMobileBar, CartSummaryPanel } from "./CartSummaryPanel";
import type { ResolvedLine } from "./cartLines";
import { removeLine, restoreLine, setQuantity } from "./cartStore";
import { readLastListing } from "./lastListing";
import { useCart } from "./useCart";

const noopSubscribe = () => () => {};

/** The /gio-hang screen. `suggestions` (server-rendered product cards) only appear in the empty state. */
export function CartPage({ suggestions }: { suggestions?: ReactNode }) {
  const { status, lines, summary } = useCart();
  const continueHref = useSyncExternalStore(noopSubscribe, readLastListing, () => "/");
  const [toast, setToast] = useState<ToastData | null>(null);
  const toastId = useRef(0);
  const headingRef = useRef<HTMLHeadingElement>(null);
  const closeToast = useCallback(() => setToast(null), []);

  // Stock may have dropped since a line was stored: persist the reduced quantity so every view agrees.
  useEffect(() => {
    for (const line of lines) if (line.adjusted) setQuantity(line.ref, line.quantity);
  }, [lines]);

  function changeQuantity(line: ResolvedLine, quantity: number) {
    setQuantity(line.ref, quantity);
  }

  function remove(line: ResolvedLine) {
    const removed = removeLine(line.ref);
    if (!removed) return;
    const options = variantLabel(line);
    toastId.current += 1;
    setToast({
      id: toastId.current,
      title: `Đã xóa ${lineName(line)} khỏi giỏ hàng`,
      detail: options,
      action: {
        label: "Hoàn tác",
        onClick: () => {
          restoreLine(removed);
          setToast(null);
        },
      },
    });
    // The focused remove button is gone; keep keyboard focus on the page rather than the document body.
    headingRef.current?.focus({ preventScroll: true });
  }

  const empty = status === "ready" && lines.length === 0;

  return (
    <div className="mx-auto max-w-7xl px-3 pb-0 pt-4 md:px-8 lg:pb-12">
      <Breadcrumb items={[{ label: "Trang chủ", href: "/" }, { label: "Giỏ hàng" }]} />
      <div className="mt-3 flex flex-wrap items-baseline gap-x-3">
        <h1 ref={headingRef} tabIndex={-1} className="font-display text-2xl font-bold tracking-tight outline-none md:text-3xl">
          Giỏ hàng
        </h1>
        {status === "ready" && lines.length > 0 && <p className="text-sm text-ink-soft">{lines.length} mặt hàng</p>}
      </div>

      <div className="mt-4">
        {status === "loading" ? (
          <CartSkeleton />
        ) : empty ? (
          <CartEmpty continueHref={continueHref} suggestions={suggestions} />
        ) : (
          <>
            <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_22rem]">
              <section aria-label="Sản phẩm trong giỏ hàng" className="overflow-hidden rounded-slot bg-shell ring-1 ring-line">
                <div aria-hidden="true" className={`hidden gap-x-4 border-b border-line bg-mist px-4 py-2.5 text-xs font-semibold text-ink-soft md:grid ${CART_COLUMNS}`}>
                  <span className="col-span-2">Sản phẩm</span>
                  <span className="text-right">Đơn giá</span>
                  <span className="text-center">Số lượng</span>
                  <span className="text-right">Thành tiền</span>
                </div>
                <ul className="divide-y divide-line">
                  {lines.map((line) => (
                    <CartLineRow key={line.key} line={line} onQuantity={changeQuantity} onRemove={remove} />
                  ))}
                </ul>
              </section>
              <div className="lg:sticky lg:top-28">
                <CartSummaryPanel summary={summary} continueHref={continueHref} />
              </div>
            </div>
            <CartMobileBar summary={summary} />
          </>
        )}
      </div>

      <Toast toast={toast} onClose={closeToast} duration={8000} />
    </div>
  );
}

