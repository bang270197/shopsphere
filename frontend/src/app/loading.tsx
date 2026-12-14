import { ProductGridSkeleton } from "@/components/ProductGridSkeleton";

export default function Loading() {
  return (
    <div className="mx-auto max-w-7xl px-3 py-6 md:px-8">
      <ProductGridSkeleton />
    </div>
  );
}
