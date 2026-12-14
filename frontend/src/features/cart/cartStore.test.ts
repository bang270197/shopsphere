import { beforeEach, describe, expect, it, vi } from "vitest";
import {
  CART_STORAGE_KEY,
  MAX_LINE_QUANTITY,
  addToCart,
  countItems,
  getCartCount,
  lineKey,
  clearCart,
  parseCart,
  readCart,
  removeLine,
  restoreLine,
  setQuantity,
  subscribeCart,
} from "./cartStore";

const readOnly = (value: string | null) => ({ getItem: (k: string) => (k === CART_STORAGE_KEY ? value : null) });

function memoryStorage() {
  const data = new Map<string, string>();
  return {
    getItem: (k: string) => data.get(k) ?? null,
    setItem: (k: string, v: string) => void data.set(k, v),
  };
}

describe("cart store reading", () => {
  it("is empty by default and tolerates bad data", () => {
    expect(countItems(readCart(readOnly(null)))).toBe(0);
    expect(readCart(readOnly("not json"))).toEqual([]);
    expect(readCart(readOnly('{"a":1}'))).toEqual([]);
  });
  it("sums quantities and ignores malformed lines", () => {
    const raw = JSON.stringify([
      { productId: "p001", quantity: 2 },
      { productId: "p002", variantSku: "X-01", quantity: 3 },
      { productId: 5, quantity: 1 },
      { productId: "p003", quantity: 0 },
    ]);
    expect(countItems(readCart(readOnly(raw)))).toBe(5);
  });
});

describe("addToCart", () => {
  it("identifies lines by product plus variant", () => {
    expect(lineKey({ productId: "p1" })).not.toBe(lineKey({ productId: "p1", variantSku: "A-01" }));
    expect(lineKey({ productId: "p1", variantSku: "A-01" })).not.toBe(lineKey({ productId: "p1", variantSku: "A-02" }));
  });

  it("merges the same product and variant, keeps others separate", () => {
    const storage = memoryStorage();
    addToCart({ productId: "p1", variantSku: "A-01" }, 1, storage);
    addToCart({ productId: "p1", variantSku: "A-01" }, 2, storage);
    addToCart({ productId: "p1", variantSku: "A-02" }, 1, storage);
    const lines = addToCart({ productId: "p2" }, 4, storage);
    expect(lines).toHaveLength(3);
    expect(lines.find((l) => l.variantSku === "A-01")?.quantity).toBe(3);
    expect(countItems(lines)).toBe(8);
  });

  it("persists to storage and survives a re-read", () => {
    const storage = memoryStorage();
    addToCart({ productId: "p9", variantSku: "Z-03" }, 2, storage);
    expect(readCart(storage)).toEqual([{ productId: "p9", variantSku: "Z-03", quantity: 2 }]);
  });

  it("persists to localStorage by default and drives the badge count", () => {
    window.localStorage.clear();
    const onChange = vi.fn();
    const unsubscribe = subscribeCart(onChange);
    expect(getCartCount()).toBe(0);
    addToCart({ productId: "p1" }, 2);
    addToCart({ productId: "p1", variantSku: "A-01" });
    expect(getCartCount()).toBe(3);
    expect(onChange).toHaveBeenCalledTimes(2);
    expect(JSON.parse(window.localStorage.getItem(CART_STORAGE_KEY)!)).toHaveLength(2);
    unsubscribe();
    addToCart({ productId: "p3" });
    expect(onChange).toHaveBeenCalledTimes(2);
  });

  it("caps a line and rejects bad quantities", () => {
    const storage = memoryStorage();
    addToCart({ productId: "p1" }, MAX_LINE_QUANTITY, storage);
    expect(addToCart({ productId: "p1" }, 5, storage)[0].quantity).toBe(MAX_LINE_QUANTITY);
    expect(() => addToCart({ productId: "p1" }, 0, storage)).toThrow(RangeError);
  });
});

describe("setQuantity", () => {
  it("sets, clamps to 1..99 and truncates; never reaches 0", () => {
    const storage = memoryStorage();
    addToCart({ productId: "p1", variantSku: "A-01" }, 2, storage);
    const ref = { productId: "p1", variantSku: "A-01" };
    expect(setQuantity(ref, 7, storage)[0].quantity).toBe(7);
    expect(setQuantity(ref, 0, storage)[0].quantity).toBe(1);
    expect(setQuantity(ref, -3, storage)[0].quantity).toBe(1);
    expect(setQuantity(ref, 5000, storage)[0].quantity).toBe(MAX_LINE_QUANTITY);
    expect(setQuantity(ref, 4.9, storage)[0].quantity).toBe(4);
    expect(readCart(storage)[0].quantity).toBe(4);
    expect(() => setQuantity(ref, Number.NaN, storage)).toThrow(RangeError);
  });
  it("leaves other lines and unknown lines alone, and only notifies on a real change", () => {
    window.localStorage.clear();
    addToCart({ productId: "p1" }, 2);
    addToCart({ productId: "p1", variantSku: "A-01" }, 2);
    const onChange = vi.fn();
    const unsubscribe = subscribeCart(onChange);
    setQuantity({ productId: "p9" }, 5);
    setQuantity({ productId: "p1" }, 2);
    expect(onChange).not.toHaveBeenCalled();
    setQuantity({ productId: "p1" }, 6);
    expect(onChange).toHaveBeenCalledTimes(1);
    expect(readCart().map((l) => l.quantity)).toEqual([6, 2]);
    unsubscribe();
  });
});

describe("removeLine and restoreLine (undo)", () => {
  it("removes one line and restores it at its old position", () => {
    const storage = memoryStorage();
    addToCart({ productId: "p1" }, 1, storage);
    addToCart({ productId: "p2", variantSku: "B-01" }, 3, storage);
    addToCart({ productId: "p3" }, 2, storage);
    const removed = removeLine({ productId: "p2", variantSku: "B-01" }, storage);
    expect(removed).toEqual({ line: { productId: "p2", variantSku: "B-01", quantity: 3 }, index: 1 });
    expect(readCart(storage).map((l) => l.productId)).toEqual(["p1", "p3"]);
    restoreLine(removed!, storage);
    expect(readCart(storage).map((l) => l.productId)).toEqual(["p1", "p2", "p3"]);
    expect(readCart(storage)[1].quantity).toBe(3);
  });
  it("returns undefined for a line that is not in the cart", () => {
    expect(removeLine({ productId: "nope" }, memoryStorage())).toBeUndefined();
  });
  it("merges into a line that was added again in the meantime instead of duplicating it", () => {
    const storage = memoryStorage();
    addToCart({ productId: "p1" }, 2, storage);
    const removed = removeLine({ productId: "p1" }, storage)!;
    addToCart({ productId: "p1" }, 1, storage);
    restoreLine(removed, storage);
    expect(readCart(storage)).toEqual([{ productId: "p1", quantity: 3 }]);
  });
  it("restores into an emptied cart even when the old index is out of range", () => {
    const storage = memoryStorage();
    addToCart({ productId: "p1" }, 1, storage);
    addToCart({ productId: "p2" }, 1, storage);
    const removed = removeLine({ productId: "p2" }, storage)!;
    clearCart(storage);
    restoreLine(removed, storage);
    expect(readCart(storage)).toEqual([{ productId: "p2", quantity: 1 }]);
  });
});

describe("clearCart and cross-tab sync", () => {
  it("empties the cart and notifies", () => {
    window.localStorage.clear();
    addToCart({ productId: "p1" }, 2);
    const onChange = vi.fn();
    const unsubscribe = subscribeCart(onChange);
    clearCart();
    expect(getCartCount()).toBe(0);
    expect(onChange).toHaveBeenCalledTimes(1);
    unsubscribe();
  });
  it("notifies subscribers when another tab changes storage (storage event)", () => {
    const onChange = vi.fn();
    const unsubscribe = subscribeCart(onChange);
    window.dispatchEvent(new StorageEvent("storage", { key: CART_STORAGE_KEY }));
    expect(onChange).toHaveBeenCalledTimes(1);
    unsubscribe();
  });
  it("parseCart tolerates null and junk", () => {
    expect(parseCart(null)).toEqual([]);
    expect(parseCart("{")).toEqual([]);
    expect(parseCart('[{"productId":"p1","quantity":2}]')).toEqual([{ productId: "p1", quantity: 2 }]);
  });
});

beforeEach(() => window.localStorage.clear());
