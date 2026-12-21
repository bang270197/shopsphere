export function Logo({ className = "" }: { className?: string }) {
  return (
    <span className={`inline-flex items-center gap-2.5 ${className}`}>
      <svg viewBox="0 0 32 32" aria-hidden="true" className="size-8">
        <circle cx="16" cy="16" r="15" className="fill-lagoon" />
        <ellipse
          cx="16"
          cy="16"
          rx="15"
          ry="6"
          transform="rotate(-24 16 16)"
          className="fill-none stroke-shell"
          strokeWidth="2"
        />
        <circle cx="25" cy="9.5" r="3.4" className="fill-marigold" />
      </svg>
      <span className="font-display text-xl font-bold tracking-tight max-[359px]:text-lg">ShopSphere</span>
    </span>
  );
}
