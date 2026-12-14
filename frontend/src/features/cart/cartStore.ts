/**
 * Client cart store: line items persisted in localStorage. A line is identified by product
 * plus variant (`variantSku` is absent for products without variants). The store keeps only
 * identity and quantity; prices, names and stock always come from the catalog (see `cartLines.ts`).
 * Stock limits are enforced where the quantity is chosen, not here.
 */
export interface CartLine {
  productId: string;
  /** SKU of the chosen variant; absent for products without variants. */
  variantSku?: string;
  quantity: number;
}

export type CartLineRef = Pick<CartLine, "productId" | "variantSku">;

export const CART_STORAGE_KEY = "shopsphere.cart";
/** Safety cap per line; stock limits are enforced where the quantity is chosen. */
export const MAX_LINE_QUANTITY = 99;

const listeners = new Set<() => void>();

type ReadStorage = Pick<Storage, "getItem">;
type WriteStorage = Pick<Storage, "getItem" | "setItem">;

/** Stable identity of a line: product, plus variant when there is one. */
export function lineKey({ productId, variantSku }: CartLineRef): string {
  return variantSku ? `${productId}::${variantSku}` : productId;
}

function isLine(l: unknown): l is CartLine {
  if (typeof l !== "object" || l === null) return false;
  const v = l as Record<string, unknown>;
  return (
    typeof v.productId === "string" &&
    (v.variantSku === undefined || typeof v.variantSku === "string") &&
    Number.isInteger(v.quantity) &&
    (v.quantity as number) > 0
  );
}

/** Parses the raw stored JSON; anything malformed yields an empty (or filtered) list. */
export function parseCart(raw: string | null): CartLine[] {
  try {
    const parsed: unknown = JSON.parse(raw ?? "[]");
    // Keep only identity and quantity: anything else stored on a line (a tampered `price`, say) is dropped here.
    return Array.isArray(parsed)
      ? parsed.filter(isLine).map((l) => ({ productId: l.productId, ...(l.variantSku ? { variantSku: l.variantSku } : {}), quantity: l.quantity }))
      : [];
  } catch {
    return [];
  }
}

export function readCart(storage: ReadStorage = window.localStorage): CartLine[] {
  return parseCart(storage.getItem(CART_STORAGE_KEY));
}

/** Raw stored cart for `useSyncExternalStore`: a string compares by value, so it is a stable snapshot. */
export function getCartSnapshot(): string {
  try {
    return window.localStorage.getItem(CART_STORAGE_KEY) ?? "[]";
  } catch {
    return "[]";
  }
}

/** Total units in the cart (sum of quantities). */
export function countItems(lines: CartLine[]): number {
  return lines.reduce((sum, line) => sum + line.quantity, 0);
}

export function getCartCount(): number {
  return countItems(readCart());
}

export function subscribeCart(onChange: () => void): () => void {
  listeners.add(onChange);
  window.addEventListener("storage", onChange);
  return () => {
    listeners.delete(onChange);
    window.removeEventListener("storage", onChange);
  };
}

/** Call after any write to the cart so subscribers in this tab update. */
export function notifyCartChanged(): void {
  listeners.forEach((l) => l());
}

/**
 * Adds `quantity` (default 1) of a product/variant. An existing line with the same identity
 * is increased instead of duplicated. Persists to localStorage and updates the header badge.
 * Returns the new line list.
 */
export function addToCart(
  ref: CartLineRef,
  quantity = 1,
  storage: WriteStorage = window.localStorage,
): CartLine[] {
  if (!Number.isInteger(quantity) || quantity < 1) throw new RangeError("quantity must be a positive integer");
  const lines = readCart(storage);
  const key = lineKey(ref);
  const existing = lines.find((l) => lineKey(l) === key);
  if (existing) {
    existing.quantity = Math.min(MAX_LINE_QUANTITY, existing.quantity + quantity);
  } else {
    lines.push({
      productId: ref.productId,
      ...(ref.variantSku ? { variantSku: ref.variantSku } : {}),
      quantity: Math.min(MAX_LINE_QUANTITY, quantity),
    });
  }
  storage.setItem(CART_STORAGE_KEY, JSON.stringify(lines));
  notifyCartChanged();
  return lines;
}

function writeCart(lines: CartLine[], storage: WriteStorage): void {
  storage.setItem(CART_STORAGE_KEY, JSON.stringify(lines));
  notifyCartChanged();
}

/**
 * Sets a line's quantity, clamped to 1..MAX_LINE_QUANTITY (a line is never set to 0; use `removeLine`).
 * Callers clamp to stock first. Unknown lines are left alone. Returns the new line list.
 */
export function setQuantity(ref: CartLineRef, quantity: number, storage: WriteStorage = window.localStorage): CartLine[] {
  if (!Number.isFinite(quantity)) throw new RangeError("quantity must be a number");
  const lines = readCart(storage);
  const key = lineKey(ref);
  const line = lines.find((l) => lineKey(l) === key);
  if (!line) return lines;
  const next = Math.max(1, Math.min(MAX_LINE_QUANTITY, Math.trunc(quantity)));
  if (next === line.quantity) return lines;
  line.quantity = next;
  writeCart(lines, storage);
  return lines;
}

/** A removed line plus where it sat, so `restoreLine` can put it back (undo). */
export interface RemovedLine {
  line: CartLine;
  index: number;
}

/** Removes a line; returns it (with its position) for undo, or undefined when it was not in the cart. */
export function removeLine(ref: CartLineRef, storage: WriteStorage = window.localStorage): RemovedLine | undefined {
  const lines = readCart(storage);
  const key = lineKey(ref);
  const index = lines.findIndex((l) => lineKey(l) === key);
  if (index < 0) return undefined;
  const [line] = lines.splice(index, 1);
  writeCart(lines, storage);
  return { line, index };
}

/**
 * Undo of `removeLine`: reinserts the line at its old position. If the shopper has added the same
 * product/variant again in the meantime, the quantities are merged instead of duplicating the line.
 */
export function restoreLine({ line, index }: RemovedLine, storage: WriteStorage = window.localStorage): CartLine[] {
  const lines = readCart(storage);
  const existing = lines.find((l) => lineKey(l) === lineKey(line));
  if (existing) {
    existing.quantity = Math.min(MAX_LINE_QUANTITY, existing.quantity + line.quantity);
  } else {
    lines.splice(Math.min(index, lines.length), 0, line);
  }
  writeCart(lines, storage);
  return lines;
}

/**
 * Takes an accepted order's lines out of the cart: each ordered quantity is subtracted from the matching line,
 * which is dropped when nothing is left. Units the shopper added after ordering stay.
 */
export function removeOrderedLines(ordered: readonly CartLine[], storage: WriteStorage = window.localStorage): CartLine[] {
  const lines = readCart(storage);
  const next: CartLine[] = [];
  for (const line of lines) {
    const taken = ordered.filter((o) => lineKey(o) === lineKey(line)).reduce((s, o) => s + o.quantity, 0);
    if (line.quantity > taken) next.push({ ...line, quantity: line.quantity - taken });
  }
  if (next.length !== lines.length || next.some((l, i) => l.quantity !== lines[i]?.quantity)) writeCart(next, storage);
  return next;
}

/** Empties the cart. */
export function clearCart(storage: WriteStorage = window.localStorage): void {
  writeCart([], storage);
}
