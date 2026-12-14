/** First-paint placeholder: checkout reads the session, address book and cart from the browser. */
export function CheckoutSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải trang thanh toán" className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_22rem]">
      <div className="space-y-5">
        {[40, 56, 36].map((h) => (
          <div key={h} className="animate-pulse rounded-slot bg-line" style={{ height: `${h * 4}px` }} />
        ))}
      </div>
      <div className="hidden h-72 animate-pulse rounded-slot bg-line lg:block" />
    </div>
  );
}
