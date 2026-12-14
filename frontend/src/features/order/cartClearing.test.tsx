import { act, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { CART_STORAGE_KEY, addToCart, readCart, removeOrderedLines } from "@/features/cart/cartStore";
import { cancelOrder, claimCartClear, getOrder, listAddresses, placeOrder } from "@/lib/api";
import { HOLD_DURATION_MS, INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { setCatalog } from "@/lib/api/runtime";
import { setup, teardown } from "@/lib/api/testkit";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import type { Product } from "@/lib/models/catalog";
import type { PaymentMethod } from "@/lib/models/order";
import { OrderPage } from "./OrderPage";

const router = { push: vi.fn(), replace: vi.fn() };
vi.mock("next/navigation", () => ({ useRouter: () => router, useSearchParams: () => new URLSearchParams() }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

let fx: Awaited<ReturnType<typeof setup>>;
const product = (id: string) => PRODUCTS.find((p) => p.id === id) as Product;
const LONG = { timeout: 4000 };

beforeEach(async () => {
  vi.clearAllMocks();
  window.localStorage.clear();
  fx = await setup();
});
afterEach(teardown);

/** Places an order for what is in the cart, as checkout does: the cart is untouched. */
async function place(method: PaymentMethod = "COD") {
  const lines = readCart().map((l) => ({ ...l }));
  const [address] = await listAddresses();
  return placeOrder({ lines, addressId: address.id, paymentMethod: method });
}

describe("the cart survives placement and is emptied only when the order is accepted", () => {
  it("a rejected order leaves the cart intact and the page offers the way back to it", async () => {
    addToCart({ productId: "p004" }, 2);
    const order = await place();
    expect(readCart()).toEqual([{ productId: "p004", quantity: 2 }]);
    setCatalog({ getProduct: (id) => (id === "p004" ? { ...product("p004"), stock: 1 } : undefined) });
    fx.advance(INVENTORY_CHECK_LATENCY_MS);

    render(<OrderPage code={order.code} />);
    await screen.findByRole("heading", { name: "Không thể đặt hàng do không đủ tồn kho" }, LONG);
    expect(screen.getAllByRole("link", { name: /Quay lại giỏ hàng/ })[0]).toHaveAttribute("href", "/gio-hang");
    expect(readCart()).toEqual([{ productId: "p004", quantity: 2 }]);
    expect((await getOrder(order.code)).status).toBe("REJECTED_OUT_OF_STOCK");
    expect(await claimCartClear(order.code)).toBeNull();
  });

  it("an order still being checked does not touch the cart", async () => {
    addToCart({ productId: "p004" }, 2);
    const order = await place();
    expect(await claimCartClear(order.code)).toBeNull();
    expect(readCart()).toHaveLength(1);
  });

  it("an accepted COD order clears exactly the ordered lines, once", async () => {
    addToCart({ productId: "p004" }, 2);
    addToCart({ productId: "p010" }, 1);
    const order = await place();
    // the customer put something else in the cart while the check was running
    addToCart({ productId: "p011" }, 1);
    fx.advance(INVENTORY_CHECK_LATENCY_MS);

    render(<OrderPage code={order.code} />);
    await waitFor(() => expect(readCart()).toEqual([{ productId: "p011", quantity: 1 }]), LONG);
    expect((await getOrder(order.code)).cartCleared).toBe(true);
  });

  it("an accepted Mock Payment order (awaiting payment) clears the cart too", async () => {
    addToCart({ productId: "p004" }, 1);
    const order = await place("MOCK_PAYMENT");
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    render(<OrderPage code={order.code} />);
    await waitFor(() => expect(readCart()).toEqual([]), LONG);
  });

  it("reloading, a second tab or a later visit never removes lines the customer added back", async () => {
    addToCart({ productId: "p004" }, 2);
    const order = await place();
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    const first = render(<OrderPage code={order.code} />);
    await waitFor(() => expect(readCart()).toEqual([]), LONG);
    first.unmount();

    addToCart({ productId: "p004" }, 1);
    addToCart({ productId: "p010" }, 1);
    const expected = [
      { productId: "p004", quantity: 1 },
      { productId: "p010", quantity: 1 },
    ];
    // reload, then two tabs at once
    render(<OrderPage code={order.code} />);
    render(<OrderPage code={order.code} />);
    await act(async () => {
      await new Promise((r) => setTimeout(r, 900));
    });
    expect(readCart()).toEqual(expected);
    expect(await claimCartClear(order.code)).toBeNull();
  });

  it("two tabs opened at the same time remove the lines once", async () => {
    addToCart({ productId: "p004" }, 2);
    addToCart({ productId: "p010" }, 1);
    const order = await place();
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    const lines = await Promise.all([claimCartClear(order.code), claimCartClear(order.code)]);
    expect(lines.filter((l) => l !== null)).toHaveLength(1);
  });

  it("units added back to the same line after ordering are kept (only the ordered quantity leaves)", async () => {
    addToCart({ productId: "p004" }, 2);
    const order = await place();
    addToCart({ productId: "p004" }, 3);
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    render(<OrderPage code={order.code} />);
    await waitFor(() => expect(readCart()).toEqual([{ productId: "p004", quantity: 3 }]), LONG);
  });

  it("expired and cancelled orders never consume the cart", async () => {
    addToCart({ productId: "p004" }, 1);
    const expired = await place("MOCK_PAYMENT");
    fx.advance(INVENTORY_CHECK_LATENCY_MS + HOLD_DURATION_MS);
    expect((await getOrder(expired.code)).status).toBe("EXPIRED");
    expect(await claimCartClear(expired.code)).toBeNull();

    const cancelled = await place("MOCK_PAYMENT");
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    await cancelOrder(cancelled.code);
    expect(await claimCartClear(cancelled.code)).toBeNull();
    expect(readCart()).toEqual([{ productId: "p004", quantity: 1 }]);
  });

  it("a second order's checkout is unaffected by the first one's claim", async () => {
    addToCart({ productId: "p004" }, 1);
    const first = await place();
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    expect(await claimCartClear(first.code)).not.toBeNull();
    removeOrderedLines((await getOrder(first.code)).lines);
    expect(readCart()).toEqual([]);

    addToCart({ productId: "p010" }, 2);
    const second = await place();
    expect(readCart()).toEqual([{ productId: "p010", quantity: 2 }]);
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    expect(await claimCartClear(second.code)).toHaveLength(1);
    expect(await claimCartClear(first.code)).toBeNull();
  });
});

describe("removeOrderedLines", () => {
  it("subtracts quantities per line and drops lines that reach zero", () => {
    addToCart({ productId: "a" }, 3);
    addToCart({ productId: "a", variantSku: "x" }, 2);
    addToCart({ productId: "b" }, 1);
    removeOrderedLines([
      { productId: "a", quantity: 1 },
      { productId: "a", variantSku: "x", quantity: 2 },
    ]);
    expect(readCart()).toEqual([
      { productId: "a", quantity: 2 },
      { productId: "b", quantity: 1 },
    ]);
  });

  it("leaves a cart that holds none of the ordered lines as it was", () => {
    addToCart({ productId: "b" }, 1);
    const before = window.localStorage.getItem(CART_STORAGE_KEY);
    removeOrderedLines([{ productId: "a", quantity: 1 }]);
    expect(window.localStorage.getItem(CART_STORAGE_KEY)).toBe(before);
  });
});
