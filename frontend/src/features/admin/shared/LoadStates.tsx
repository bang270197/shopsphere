/** The loading and failure blocks every admin list and detail screen shares (first lifted for 0021). */

export function ListSkeleton({ label, rows = 5, rowClass = "h-16" }: { label: string; rows?: number; rowClass?: string }) {
  return (
    <div role="status" aria-label={label} className="space-y-2">
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className={`${rowClass} animate-pulse rounded-tile bg-line`} />
      ))}
    </div>
  );
}

export function LoadFailure({ message, retryLabel, onRetry }: { message: string; retryLabel: string; onRetry: () => void }) {
  return (
    <div role="alert" className="flex flex-wrap items-center gap-3 rounded-tile bg-sale-soft px-4 py-3 text-sm font-medium text-sale-deep">
      <span>{message}</span>
      <button type="button" onClick={onRetry} className="rounded-tile border border-sale px-3 py-1 font-semibold hover:bg-shell">
        {retryLabel}
      </button>
    </div>
  );
}
