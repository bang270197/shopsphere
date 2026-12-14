import { BRAND_SPEC_LABEL, OPTION_GROUPS_MAX, VALUES_PER_GROUP_MAX, combinations, suggestVariantSku } from "@/lib/api/productRules";
import { slugFromName } from "@/lib/api/categoryRules";
import { foldText } from "@/lib/slug";
import type { AdminProduct, ProductInput, VariantInput } from "@/lib/models/admin";

/**
 * The product form's state and its pure conversions (ticket 0019). Everything staff type is text until `toInput`;
 * keys identify rows across edits (reordering, regenerating the variants table) and never reach the adapter.
 */

let counter = 0;
export const newKey = (): string => `k${(counter += 1)}`;

export interface ImageRow {
  key: string;
  /** `placeholder` draws the built-in artwork (no url stored). */
  kind: "placeholder" | "url";
  url: string;
  alt: string;
}

export interface SpecDraft {
  key: string;
  label: string;
  value: string;
}

export interface GroupDraft {
  key: string;
  name: string;
  values: string[];
}

export interface VariantRow {
  key: string;
  sku: string;
  /** The chosen value per group key. */
  values: Record<string, string>;
  /** Own price and sale price; empty means "the product's". */
  price: string;
  salePrice: string;
  active: boolean;
  /** Initial on-hand of a new row (text). */
  stock: string;
  /** Saved before: its SKU is fixed and its stock is adjusted in inventory. */
  existing: boolean;
  onHand: number;
  usage: { orders: number; reserved: number };
  /** The image row it shows, by `ImageRow.key`. */
  imageKey?: string;
}

export interface FormState {
  name: string;
  slug: string;
  /** The slug was typed (or loaded); until then it follows the name. */
  slugTouched: boolean;
  brand: string;
  categoryId: string;
  subcategoryId: string;
  sku: string;
  shortDescription: string;
  description: string;
  specs: SpecDraft[];
  images: ImageRow[];
  price: string;
  salePrice: string;
  stock: string;
  groups: GroupDraft[];
  variants: VariantRow[];
}

export function emptyForm(sku: string): FormState {
  return {
    name: "",
    slug: "",
    slugTouched: false,
    brand: "",
    categoryId: "",
    subcategoryId: "",
    sku,
    shortDescription: "",
    description: "",
    specs: [],
    images: [{ key: newKey(), kind: "placeholder", url: "", alt: "" }],
    price: "",
    salePrice: "",
    stock: "0",
    groups: [],
    variants: [],
  };
}

export function formFromProduct(p: AdminProduct): FormState {
  const images: ImageRow[] = p.images.map((image) => ({ key: newKey(), kind: image.url ? "url" : "placeholder", url: image.url ?? "", alt: image.alt }));
  // Groups in the order they first appear, values in the order they first appear.
  const groups: GroupDraft[] = [];
  for (const v of p.variants) {
    for (const [name, value] of Object.entries(v.options)) {
      let group = groups.find((g) => g.name === name);
      if (!group) groups.push((group = { key: newKey(), name, values: [] }));
      if (!group.values.includes(value)) group.values.push(value);
    }
  }
  const variants: VariantRow[] = p.variants.map((v) => ({
    key: newKey(),
    sku: v.sku,
    values: Object.fromEntries(groups.map((g) => [g.key, v.options[g.name] ?? ""])),
    price: v.price === p.price ? "" : String(v.price),
    salePrice: v.salePrice === undefined || v.salePrice === p.salePrice ? "" : String(v.salePrice),
    active: v.active,
    stock: "0",
    existing: true,
    onHand: v.onHand,
    usage: v.usage,
    ...(v.imageIndex !== undefined && images[v.imageIndex] ? { imageKey: images[v.imageIndex].key } : {}),
  }));
  return {
    name: p.name,
    slug: p.slug,
    slugTouched: true,
    brand: p.brand,
    categoryId: p.categoryId,
    subcategoryId: p.subcategoryId,
    sku: p.sku,
    shortDescription: p.shortDescription,
    description: p.description,
    specs: p.specs.filter((s) => foldText(s.label) !== foldText(BRAND_SPEC_LABEL)).map((s) => ({ key: newKey(), label: s.label, value: s.value })),
    images,
    price: String(p.price),
    salePrice: p.salePrice === undefined ? "" : String(p.salePrice),
    stock: String(p.onHand),
    groups,
    variants,
  };
}

/** Text typed as money ("1.250.000", "1250000 ₫") to an integer; `NaN` when it is empty or not a plain number. */
export function parseMoney(text: string): number {
  const compact = text.replace(/[\s.,₫đ]/gi, "");
  return /^\d+$/.test(compact) ? Number(compact) : Number.NaN;
}

/** The sale price as the adapter wants it: absent for an empty box, `NaN` (invalid) for a box with something unreadable. */
const optionalMoney = (text: string): number | undefined => (text.trim() === "" ? undefined : parseMoney(text));

/** The slug the form shows and submits: the typed one, else the one generated from the name. */
export function slugOf(state: Pick<FormState, "name" | "slug" | "slugTouched">): string {
  return state.slugTouched ? state.slug : slugFromName(state.name);
}

/** Group-level problems the variants table cannot show (a group without a name or without values, a repeated name). */
export function groupProblem(groups: readonly GroupDraft[]): "empty" | "duplicate" | undefined {
  if (groups.some((g) => g.name.trim() === "" || g.values.length === 0)) return "empty";
  const names = groups.map((g) => foldText(g.name));
  if (new Set(names).size !== names.length) return "duplicate";
  return undefined;
}

export function toInput(state: FormState, mode: "create" | "edit"): ProductInput {
  const groupName = new Map(state.groups.map((g) => [g.key, g.name.trim()]));
  const variants: VariantInput[] = state.variants.map((row) => {
    const imageIndex = row.imageKey ? state.images.findIndex((i) => i.key === row.imageKey) : -1;
    const price = optionalMoney(row.price);
    const salePrice = optionalMoney(row.salePrice);
    return {
      sku: row.sku,
      options: Object.fromEntries(state.groups.map((g) => [groupName.get(g.key)!, row.values[g.key] ?? ""])),
      ...(price !== undefined ? { price } : {}),
      ...(salePrice !== undefined ? { salePrice } : {}),
      active: row.active,
      ...(row.existing ? {} : { stock: row.stock.trim() === "" ? 0 : parseMoney(row.stock) }),
      ...(imageIndex >= 0 ? { imageIndex } : {}),
    };
  });
  const sale = optionalMoney(state.salePrice);
  const hasVariants = variants.length > 0;
  return {
    name: state.name,
    slug: slugOf(state),
    brand: state.brand,
    categoryId: state.categoryId,
    subcategoryId: state.subcategoryId,
    ...(mode === "create" ? { sku: state.sku } : {}),
    shortDescription: state.shortDescription,
    description: state.description,
    specs: state.specs.map((s) => ({ label: s.label, value: s.value })),
    images: state.images.map((i) => ({ alt: i.alt, ...(i.kind === "url" ? { url: i.url } : {}) })),
    price: parseMoney(state.price),
    ...(sale !== undefined ? { salePrice: sale } : {}),
    ...(!hasVariants && mode === "create" ? { stock: state.stock.trim() === "" ? 0 : parseMoney(state.stock) } : {}),
    ...(hasVariants ? { variants } : {}),
  };
}

// ---------------------------------------------------------------- variants generator

const signature = (groups: readonly GroupDraft[], row: Pick<VariantRow, "values">) => JSON.stringify(groups.map((g) => row.values[g.key] ?? ""));

/**
 * The variants table for the current groups: one row per combination. A combination that already has a row keeps it
 * (SKU, prices, stock, switch), a new one gets a suggested SKU, and a row whose combination no longer exists is dropped.
 */
export function syncVariants(groups: readonly GroupDraft[], rows: readonly VariantRow[], productSku: string): VariantRow[] {
  const combos = combinations(groups.map((g) => ({ name: g.name, values: g.values })));
  const byCombo = new Map(rows.map((r) => [signature(groups, r), r]));
  const taken = new Set(rows.map((r) => r.sku.trim().toUpperCase()));
  return combos.map((combo) => {
    const values = Object.fromEntries(groups.map((g, i) => [g.key, combo[i]]));
    const kept = byCombo.get(signature(groups, { values }));
    if (kept) return kept;
    const sku = suggestVariantSku(productSku, combo, taken);
    taken.add(sku);
    return { key: newKey(), sku, values, price: "", salePrice: "", active: true, stock: "0", existing: false, onHand: 0, usage: { orders: 0, reserved: 0 } };
  });
}

/** Adds a group (max three); an empty group makes no rows until it has a value. */
export function addGroup(state: FormState): FormState {
  if (state.groups.length >= OPTION_GROUPS_MAX) return state;
  const groups = [...state.groups, { key: newKey(), name: "", values: [] }];
  return { ...state, groups, variants: syncVariants(groups, state.variants, state.sku) };
}

export function updateGroup(state: FormState, key: string, patch: Partial<Pick<GroupDraft, "name" | "values">>): FormState {
  const groups = state.groups.map((g) => (g.key === key ? { ...g, ...patch } : g));
  return { ...state, groups, variants: syncVariants(groups, state.variants, state.sku) };
}

export function removeGroup(state: FormState, key: string): FormState {
  const groups = state.groups.filter((g) => g.key !== key);
  const variants = groups.length === 0 ? [] : syncVariants(groups, state.variants, state.sku);
  return { ...state, groups, variants };
}

/** Adds a value to a group unless it is empty, repeated (ignoring case) or the group is full. */
export function addValue(state: FormState, key: string, value: string): FormState {
  const clean = value.replace(/\s+/g, " ").trim();
  const group = state.groups.find((g) => g.key === key);
  if (!group || clean === "" || group.values.length >= VALUES_PER_GROUP_MAX || group.values.some((v) => foldText(v) === foldText(clean))) return state;
  return updateGroup(state, key, { values: [...group.values, clean] });
}

export function removeValue(state: FormState, key: string, value: string): FormState {
  const group = state.groups.find((g) => g.key === key);
  if (!group) return state;
  return updateGroup(state, key, { values: group.values.filter((v) => v !== value) });
}

/** Whether a value belongs to a saved variant that orders contain, so it cannot be dropped. */
export function valueInUse(state: FormState, groupKey: string, value: string): boolean {
  return state.variants.some((r) => r.existing && r.values[groupKey] === value && r.usage.orders > 0);
}

/** Whether any saved variant is in an order (then the whole variant structure is fixed). */
export function structureLocked(state: FormState): boolean {
  return state.variants.some((r) => r.existing && r.usage.orders > 0);
}

export function comboLabel(state: Pick<FormState, "groups">, row: Pick<VariantRow, "values">): string {
  return state.groups.map((g) => row.values[g.key]).filter(Boolean).join(" / ");
}

export function isDirty(state: FormState, saved: FormState): boolean {
  return JSON.stringify(state) !== JSON.stringify(saved);
}
