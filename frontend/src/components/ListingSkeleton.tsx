import { ProductGridSkeleton } from "./ProductGridSkeleton";

/** Loading placeholder shaped like the listing: title, filter sidebar and a product grid. */
export function ListingSkeleton() {
  return (
    <div className="mx-auto max-w-7xl px-3 pb-12 pt-4 md:px-8">
      <div className="h-4 w-40 animate-pulse rounded bg-line" />
      <div className="mt-3 h-24 animate-pulse rounded-slot bg-line" />
      <div className="mt-5 grid gap-6 lg:grid-cols-[18rem_1fr]">
        <div className="hidden h-[34rem] animate-pulse rounded-slot bg-line lg:block" />
        <div>
          <div className="mb-4 flex gap-2">
            {[0, 1, 2, 3].map((i) => (
              <div key={i} className="h-10 w-24 animate-pulse rounded-full bg-line" />
            ))}
          </div>
          <ProductGridSkeleton count={12} />
        </div>
      </div>
    </div>
  );
}
