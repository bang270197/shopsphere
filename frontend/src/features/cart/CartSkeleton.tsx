/** First-paint placeholder shaped like the cart (the cart is read from the browser, so the server cannot render it). */
export function CartSkeleton() {
  return (
    <div aria-busy="true" aria-label="Đang tải giỏ hàng" role="status" className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_22rem]">
      <div className="divide-y divide-line overflow-hidden rounded-slot bg-shell ring-1 ring-line">
        {[0, 1, 2].map((i) => (
          <div key={i} className="flex gap-3 p-4">
            <div className="size-20 shrink-0 animate-pulse rounded-tile bg-line" />
            <div className="flex-1 space-y-2.5 pt-1">
              <div className="h-4 w-3/4 animate-pulse rounded bg-line" />
              <div className="h-3 w-1/3 animate-pulse rounded bg-line" />
              <div className="h-8 w-28 animate-pulse rounded bg-line" />
            </div>
          </div>
        ))}
      </div>
      <div className="hidden h-64 animate-pulse rounded-slot bg-line lg:block" />
    </div>
  );
}
