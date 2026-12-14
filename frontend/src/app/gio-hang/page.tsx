import type { Metadata } from "next";
import { CartPage } from "@/features/cart/CartPage";
import { ProductCard } from "@/features/catalog/ProductCard";
import { listBestSellers } from "@/lib/api";

export const metadata: Metadata = { title: "Giỏ hàng" };

/** The cart itself is read in the browser; only the empty-state suggestions come from the server. */
export default async function Page() {
  const products = await listBestSellers(4);
  return (
    <CartPage
      suggestions={
        <section aria-labelledby="cart-suggestions" className="mt-8">
          <h2 id="cart-suggestions" className="font-display text-xl font-bold tracking-tight">
            Có thể bạn sẽ thích
          </h2>
          <ul className="mt-3 grid grid-cols-2 gap-2.5 md:grid-cols-4 md:gap-3">
            {products.map((product) => (
              <li key={product.id}>
                <ProductCard product={product} />
              </li>
            ))}
          </ul>
        </section>
      }
    />
  );
}
