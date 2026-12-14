import { render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { availableUnits, resolveLine } from "@/features/cart/cartLines";
import { ProductCard } from "@/features/catalog/ProductCard";
import { listAddresses, listProducts, placeOrder } from "@/lib/api";
import { INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { setup, teardown, type Fixture } from "@/lib/api/testkit";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import type { Product } from "@/lib/models/catalog";

vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

const p010 = PRODUCTS.find((p) => p.id === "p010") as Product; // 4 on hand
let fx: Fixture;
beforeEach(async () => void (fx = await setup()));
afterEach(teardown);

async function reserve(quantity: number) {
  const [address] = await listAddresses();
  await placeOrder({ lines: [{ productId: "p010", quantity }], addressId: address.id, paymentMethod: "COD" });
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
}

describe("reservation-aware stock everywhere", () => {
  it("the cart's availableUnits seam subtracts active reservations", async () => {
    expect(availableUnits(p010)).toBe(4);
    await reserve(3);
    expect(availableUnits(p010)).toBe(1);
    const line = resolveLine({ productId: "p010", quantity: 4 }, p010);
    expect(line.available).toBe(1);
    expect(line.quantity).toBe(1);
    expect(line.adjusted).toBe(true);
  });

  it("a card shows Sắp hết hàng, then Hết hàng, as stock is reserved", async () => {
    const { unmount } = render(<ProductCard product={p010} />);
    expect(screen.queryByText("Sắp hết hàng")).toBeInTheDocument(); // 4 < 5: low stock already
    unmount();
    await reserve(4);
    render(<ProductCard product={p010} />);
    expect(await screen.findByText("Hết hàng")).toBeInTheDocument();
  });

  it("the listing's 'còn hàng' filter follows available units", async () => {
    const inStock = () => listProducts({ availability: "in-stock", limit: 100 }).then((r) => r.items.map((p) => p.id));
    const outOfStock = () => listProducts({ availability: "out-of-stock", limit: 100 }).then((r) => r.items.map((p) => p.id));
    expect(await inStock()).toContain("p010");
    expect(await outOfStock()).not.toContain("p010");
    await reserve(4);
    expect(await inStock()).not.toContain("p010");
    expect(await outOfStock()).toContain("p010");
  });
});
