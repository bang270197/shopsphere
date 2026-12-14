/** Loading placeholder shaped like a product card grid. */
export function ProductGridSkeleton({ count = 8 }: { count?: number }) {
  return (
    <div aria-busy="true" aria-label="Đang tải sản phẩm" className="grid grid-cols-2 gap-3 md:grid-cols-4">
      {Array.from({ length: count }, (_, i) => (
        <div key={i} className="overflow-hidden rounded-tile border border-line bg-shell">
          <div className="aspect-square animate-pulse bg-mist" />
          <div className="space-y-2 p-3">
            <div className="h-3 animate-pulse rounded bg-mist" />
            <div className="h-3 w-2/3 animate-pulse rounded bg-mist" />
            <div className="h-5 w-1/2 animate-pulse rounded bg-mist" />
          </div>
        </div>
      ))}
    </div>
  );
}
