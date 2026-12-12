/** Orbiting-circles motif: the one memorable element on the page. */
function Orbit() {
  return (
    <div aria-hidden="true" className="relative mx-auto aspect-square w-full max-w-md animate-orbit-in">
      <div className="absolute inset-0 rounded-full border-2 border-dashed border-lagoon/40" />
      <div className="absolute inset-[14%] rounded-full bg-lagoon" />
      <div className="absolute inset-[14%] rounded-full border-[10px] border-shell/15" />
      <div className="absolute right-[6%] top-[14%] size-[18%] rounded-full bg-marigold" />
      <div className="absolute bottom-[10%] left-[14%] size-[10%] rounded-full bg-ink" />
      <div className="absolute left-[2%] top-[42%] size-[7%] rounded-full bg-shell ring-2 ring-lagoon" />
    </div>
  );
}

export function Hero() {
  return (
    <section className="mx-auto grid max-w-6xl items-center gap-12 px-5 py-14 sm:px-8 md:grid-cols-[1.1fr_0.9fr] md:py-24">
      <div>
        <h1 className="font-display text-4xl font-bold leading-[1.05] tracking-tight sm:text-6xl">
          Find it once. Check out in minutes.
        </h1>
        <p className="mt-6 max-w-[52ch] text-lg leading-relaxed text-ink-soft">
          Browse the full range, keep everything you want in one cart, and track your order from
          the same place.
        </p>
        <div className="mt-8">
          <span
            aria-disabled="true"
            title="Coming soon"
            className="inline-flex cursor-not-allowed items-center rounded-full bg-ink/80 px-7 py-3.5 text-base font-semibold text-shell"
          >
            Browse products
          </span>
          <p className="mt-3 text-sm text-ink-soft">The catalog opens once products are loaded.</p>
        </div>
      </div>
      <Orbit />
    </section>
  );
}
