/** Empty state: the catalog feature will supply the products. */
export function FeaturedProducts() {
  return (
    <section aria-labelledby="featured-heading" className="mx-auto max-w-6xl px-5 pb-20 sm:px-8">
      <h2 id="featured-heading" className="font-display text-2xl font-bold tracking-tight sm:text-3xl">
        Featured products
      </h2>
      <div className="mt-6 flex flex-col items-center rounded-slot border-2 border-dashed border-line bg-shell px-6 py-16 text-center">
        <span aria-hidden="true" className="mb-5 size-12 rounded-full border-4 border-marigold" />
        <p className="font-display text-xl font-semibold">No products to show yet</p>
        <p className="mt-2 max-w-[44ch] text-ink-soft">
          Featured items will appear here as soon as the catalog has products to show.
        </p>
      </div>
    </section>
  );
}
