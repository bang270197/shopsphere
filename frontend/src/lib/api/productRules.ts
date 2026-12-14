import { formatVnd } from "../format";
import type { ProductInput, ProductFieldErrors, VariantInput } from "../models/admin";
import type { ProductImage, SpecRow } from "../models/catalog";
import { foldText } from "../slug";
import { cleanName, effectiveSlug, validateSlug } from "./categoryRules";

/**
 * Pure product rules (ticket 0019), shared by the form and the adapter so both say the same thing. Every message is
 * Vietnamese and names what to do. Field keys are the ones documented on `ProductFieldErrors`.
 */

export const PRODUCT_NAME_MAX = 120;
export const BRAND_MAX = 60;
export const SHORT_DESCRIPTION_MAX = 300;
export const DESCRIPTION_MAX = 5000;
export const SPEC_ROWS_MAX = 30;
export const SPEC_LABEL_MAX = 60;
export const SPEC_VALUE_MAX = 200;
export const IMAGES_MAX = 10;
export const ALT_MAX = 120;
export const URL_MAX = 500;
export const SKU_MIN = 3;
export const SKU_MAX = 32;
export const PRICE_MIN = 1_000;
export const PRICE_MAX = 999_999_999;
export const STOCK_MAX = 1_000_000;
export const OPTION_GROUPS_MAX = 3;
export const OPTION_NAME_MAX = 30;
export const OPTION_VALUE_MAX = 40;
export const VALUES_PER_GROUP_MAX = 12;
export const VARIANTS_MAX = 60;

/** The spec row the product page derives from the brand; staff never edit it by hand. */
export const BRAND_SPEC_LABEL = "Thương hiệu";

const SKU_PATTERN = /^[A-Z0-9]+(?:-[A-Z0-9]+)*$/;

export const SKU_TAKEN_MESSAGE = "Mã SKU này đã được dùng cho một sản phẩm hoặc phân loại khác. Hãy nhập mã khác.";
export const PRODUCT_SLUG_TAKEN_MESSAGE = "Đường dẫn này đã được dùng cho một sản phẩm khác. Hãy chọn đường dẫn khác.";

/** SKUs are stored in capitals without surrounding spaces, so "abc-1" and "ABC-1" are the same code. */
export function normalizeSku(sku: string): string {
  return sku.trim().toUpperCase();
}

export function cleanText(text: string): string {
  return text.replace(/\r\n?/g, "\n").trim();
}

export function validateProductName(name: string): string | undefined {
  const clean = cleanName(name);
  if (clean === "") return "Nhập tên sản phẩm.";
  if (clean.length > PRODUCT_NAME_MAX) return `Tên sản phẩm tối đa ${PRODUCT_NAME_MAX} ký tự.`;
  return undefined;
}

export function validateBrand(brand: string): string | undefined {
  const clean = cleanName(brand);
  if (clean === "") return "Nhập thương hiệu.";
  if (clean.length > BRAND_MAX) return `Thương hiệu tối đa ${BRAND_MAX} ký tự.`;
  return undefined;
}

export function validateSku(sku: string | undefined): string | undefined {
  const value = normalizeSku(sku ?? "");
  if (value === "") return "Nhập mã SKU.";
  if (value.length < SKU_MIN || value.length > SKU_MAX) return `Mã SKU dài từ ${SKU_MIN} đến ${SKU_MAX} ký tự.`;
  if (!SKU_PATTERN.test(value)) return "Mã SKU chỉ gồm chữ cái không dấu, chữ số và dấu gạch ngang, ví dụ: NOV-00041.";
  return undefined;
}

const isMoney = (n: unknown): n is number => typeof n === "number" && Number.isInteger(n);

export function validatePrice(price: unknown): string | undefined {
  if (!isMoney(price) || price < PRICE_MIN || price > PRICE_MAX) return `Nhập giá bán là số nguyên từ ${formatVnd(PRICE_MIN)} đến ${formatVnd(PRICE_MAX)}.`;
  return undefined;
}

/** `salePrice` absent means no sale price. `price` is the list price it must stay under (when that is itself valid). */
export function validateSalePrice(salePrice: unknown, price: unknown): string | undefined {
  if (salePrice === undefined) return undefined;
  if (!isMoney(salePrice) || salePrice < PRICE_MIN) return `Giá khuyến mãi là số nguyên từ ${formatVnd(PRICE_MIN)}. Để trống nếu không giảm giá.`;
  if (isMoney(price) && salePrice >= price) return `Giá khuyến mãi phải thấp hơn giá bán (${formatVnd(price)}).`;
  return undefined;
}

export function validateStock(stock: unknown): string | undefined {
  if (stock === undefined) return undefined;
  if (typeof stock !== "number" || !Number.isInteger(stock) || stock < 0 || stock > STOCK_MAX) return `Tồn kho là số nguyên từ 0 đến ${STOCK_MAX.toLocaleString("vi-VN")}.`;
  return undefined;
}

export function validateImageUrl(url: string): string | undefined {
  const value = url.trim();
  if (value === "") return "Nhập đường dẫn ảnh hoặc xóa dòng này.";
  if (value.length > URL_MAX) return `Đường dẫn ảnh tối đa ${URL_MAX} ký tự.`;
  if (!/^(https?:\/\/[^\s/]+\S*|\/[^\s/]\S*)$/i.test(value)) return "Đường dẫn ảnh phải bắt đầu bằng https:// hoặc http://, ví dụ: https://example.com/anh.jpg.";
  return undefined;
}

/** The spec rows that will be stored: both parts cleaned; a row left completely empty is dropped. */
export function cleanSpecs(specs: readonly SpecRow[]): SpecRow[] {
  return specs.map((s) => ({ label: cleanName(s.label), value: cleanName(s.value) })).filter((s) => s.label !== "" || s.value !== "");
}

export function validateImages(images: readonly ProductImage[], fields: Record<string, string>): void {
  if (images.length === 0) fields.images = "Thêm ít nhất một ảnh hoặc dùng ảnh minh họa.";
  else if (images.length > IMAGES_MAX) fields.images = `Mỗi sản phẩm có tối đa ${IMAGES_MAX} ảnh.`;
  images.forEach((image, i) => {
    if (image.url !== undefined) {
      const error = validateImageUrl(image.url);
      if (error) fields[`images.${i}.url`] = error;
    }
    const alt = cleanName(image.alt);
    if (alt === "") fields[`images.${i}.alt`] = "Nhập mô tả ảnh để người dùng trình đọc màn hình biết ảnh thể hiện gì.";
    else if (alt.length > ALT_MAX) fields[`images.${i}.alt`] = `Mô tả ảnh tối đa ${ALT_MAX} ký tự.`;
  });
}

export function validateSpecs(specs: readonly SpecRow[], fields: Record<string, string>): void {
  if (specs.length > SPEC_ROWS_MAX) fields.specs = `Tối đa ${SPEC_ROWS_MAX} dòng thông số.`;
  specs.forEach((row, i) => {
    const label = cleanName(row.label);
    const value = cleanName(row.value);
    if (label === "" && value === "") return;
    if (label === "") fields[`specs.${i}.label`] = "Nhập tên thông số.";
    else if (label.length > SPEC_LABEL_MAX) fields[`specs.${i}.label`] = `Tên thông số tối đa ${SPEC_LABEL_MAX} ký tự.`;
    if (value === "") fields[`specs.${i}.value`] = "Nhập giá trị thông số.";
    else if (value.length > SPEC_VALUE_MAX) fields[`specs.${i}.value`] = `Giá trị thông số tối đa ${SPEC_VALUE_MAX} ký tự.`;
  });
}

/** Stable text for an options record, group order ignored: the identity of a combination. */
export function optionsKey(options: Record<string, string>): string {
  return JSON.stringify(Object.entries(options).sort(([a], [b]) => a.localeCompare(b)));
}

/** The variant-level rules. `productPrice` is the price a variant without its own inherits. */
export function validateVariants(variants: readonly VariantInput[], productPrice: unknown, fields: Record<string, string>): void {
  if (variants.length === 0) return;
  if (variants.length > VARIANTS_MAX) fields.variants = `Mỗi sản phẩm có tối đa ${VARIANTS_MAX} phân loại.`;
  const groupNames = Object.keys(variants[0].options);
  if (groupNames.length === 0) fields.variants = "Thêm ít nhất một nhóm phân loại, ví dụ Màu sắc.";
  if (groupNames.length > OPTION_GROUPS_MAX) fields.variants = `Tối đa ${OPTION_GROUPS_MAX} nhóm phân loại.`;
  for (const name of groupNames) {
    if (cleanName(name) === "") fields.variants = "Nhập tên cho từng nhóm phân loại.";
    else if (cleanName(name).length > OPTION_NAME_MAX) fields.variants = `Tên nhóm phân loại tối đa ${OPTION_NAME_MAX} ký tự.`;
  }
  const seenSkus = new Map<string, number>();
  const seenCombos = new Set<string>();
  variants.forEach((v, i) => {
    const key = (field: string) => `variants.${i}.${field}`;
    const skuError = validateSku(v.sku);
    if (skuError) fields[key("sku")] = skuError;
    else {
      const sku = normalizeSku(v.sku);
      if (seenSkus.has(sku)) fields[key("sku")] = "Mã SKU này bị trùng với một phân loại khác trong danh sách.";
      seenSkus.set(sku, i);
    }
    const names = Object.keys(v.options);
    if (names.length !== groupNames.length || !names.every((n) => groupNames.includes(n))) fields.variants = "Mọi phân loại phải có đủ các nhóm giống nhau.";
    for (const value of Object.values(v.options)) {
      if (cleanName(value) === "") fields.variants = "Nhập giá trị cho từng nhóm phân loại.";
      else if (cleanName(value).length > OPTION_VALUE_MAX) fields.variants = `Giá trị phân loại tối đa ${OPTION_VALUE_MAX} ký tự.`;
    }
    const combo = optionsKey(v.options);
    if (seenCombos.has(combo)) fields.variants = "Có hai phân loại trùng tổ hợp lựa chọn.";
    seenCombos.add(combo);
    if (v.price !== undefined) {
      const error = validatePrice(v.price);
      if (error) fields[key("price")] = error;
    }
    const saleError = validateSalePrice(v.salePrice, v.price ?? productPrice);
    if (saleError) fields[key("salePrice")] = saleError;
    const stockError = validateStock(v.stock);
    if (stockError) fields[key("stock")] = stockError;
  });
  if (!variants.some((v) => v.active !== false)) fields.variants = "Cần ít nhất một phân loại đang bán.";
}

export interface CategoryRef {
  id: string;
  children: { id: string }[];
}

/**
 * Every field-level problem of a product input, keyed as documented on `ProductFieldErrors`; empty when it is valid.
 * `categories` is the tree to check the category choice against (omit to skip that check).
 */
export function validateProductInput(input: ProductInput, categories?: readonly CategoryRef[]): Record<string, string> {
  const fields: Record<string, string> = {};
  const name = validateProductName(input.name);
  if (name) fields.name = name;
  const slug = validateSlug(input.slug ?? "", input.name);
  if (slug) fields.slug = slug;
  const brand = validateBrand(input.brand);
  if (brand) fields.brand = brand;
  if (categories) {
    const category = categories.find((c) => c.id === input.categoryId);
    if (!category) fields.category = "Chọn danh mục cho sản phẩm.";
    else if (!category.children.some((s) => s.id === input.subcategoryId)) fields.subcategory = "Chọn danh mục con của danh mục này.";
  }
  if ((input.shortDescription ?? "").trim().length > SHORT_DESCRIPTION_MAX) fields.shortDescription = `Mô tả ngắn tối đa ${SHORT_DESCRIPTION_MAX} ký tự.`;
  const description = cleanText(input.description);
  if (description === "") fields.description = "Nhập mô tả chi tiết cho sản phẩm.";
  else if (description.length > DESCRIPTION_MAX) fields.description = `Mô tả chi tiết tối đa ${DESCRIPTION_MAX.toLocaleString("vi-VN")} ký tự.`;
  validateSpecs(input.specs, fields);
  validateImages(input.images, fields);
  const price = validatePrice(input.price);
  if (price) fields.price = price;
  const sale = validateSalePrice(input.salePrice, input.price);
  if (sale) fields.salePrice = sale;
  const stock = validateStock(input.stock);
  if (stock) fields.stock = stock;
  validateVariants(input.variants ?? [], input.price, fields);
  return fields;
}

/** The slug that will be stored: the typed one, else generated from the name. */
export function productSlug(input: Pick<ProductInput, "slug" | "name">): string {
  return effectiveSlug(input.slug, input.name);
}

export function productFieldErrors(fields: Record<string, string>, extra?: Omit<ProductFieldErrors, "fields">): ProductFieldErrors {
  return { fields, ...extra };
}

// ---------------------------------------------------------------- variants generator

export interface OptionGroupDraft {
  name: string;
  values: string[];
}

/** Every combination of the groups' values, the first group varying slowest. Empty when any group has no value. */
export function combinations(groups: readonly OptionGroupDraft[]): string[][] {
  if (groups.length === 0 || groups.some((g) => g.values.length === 0)) return [];
  return groups.reduce<string[][]>((rows, group) => rows.flatMap((row) => group.values.map((value) => [...row, value])), [[]]);
}

const initials = (value: string) => foldText(value).replace(/[^a-z0-9]+/g, "").toUpperCase().slice(0, 4);

/** A SKU for a combination: the product SKU plus a short token per value (NOV-00041-DEN-256G), made unique against `taken`. */
export function suggestVariantSku(productSku: string, values: readonly string[], taken: ReadonlySet<string>): string {
  const base = normalizeSku(productSku) || "SKU";
  const tokens = values.map(initials).filter(Boolean).join("-");
  const first = tokens ? `${base}-${tokens}` : `${base}-01`;
  const fits = (candidate: string) => candidate.length <= SKU_MAX && !taken.has(candidate);
  if (fits(first)) return first;
  for (let n = 2; n < 1000; n += 1) {
    const candidate = `${first}-${n}`;
    if (candidate.length <= SKU_MAX && !taken.has(candidate)) return candidate;
    const short = `${base}-${String(n).padStart(2, "0")}`;
    if (!taken.has(short) && short.length <= SKU_MAX) return short;
  }
  return first;
}

/** The product-level price pair shown on cards: the cheapest active variant's (list price and sale price together). */
export function cheapestPrice(variants: readonly { price: number; salePrice?: number; active?: boolean }[]): { price: number; salePrice?: number } | undefined {
  let best: { price: number; salePrice?: number } | undefined;
  for (const v of variants) {
    if (v.active === false) continue;
    const effective = v.salePrice !== undefined && v.salePrice < v.price ? v.salePrice : v.price;
    const bestEffective = best ? (best.salePrice !== undefined && best.salePrice < best.price ? best.salePrice : best.price) : Infinity;
    if (effective < bestEffective) best = { price: v.price, ...(v.salePrice !== undefined && v.salePrice < v.price ? { salePrice: v.salePrice } : {}) };
  }
  return best;
}
