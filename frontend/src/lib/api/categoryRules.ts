import type { ArtIcon, Tone } from "../models/catalog";
import { slugify } from "../slug";

/** Pure category rules (ticket 0018), shared by the form and the adapter so both say the same thing. */

export const CATEGORY_NAME_MAX = 60;

export const TONES: readonly Tone[] = ["sky", "indigo", "teal", "amber", "rose", "peach", "green", "slate"];
export const ART_ICONS: readonly ArtIcon[] = ["phone", "laptop", "audio", "home", "fashion", "baby", "health", "book"];

export const DEFAULT_TONE: Tone = "slate";
export const DEFAULT_ICON: ArtIcon = "book";

const SLUG_PATTERN = /^[a-z0-9]+(?:-[a-z0-9]+)*$/;

/** Collapses runs of spaces and trims, so "  Máy  ảnh " is stored as "Máy ảnh". */
export function cleanName(name: string): string {
  return name.replace(/\s+/g, " ").trim();
}

/** The slug generated from a name: diacritics folded, đ to d, words joined by hyphens. */
export function slugFromName(name: string): string {
  return slugify(cleanName(name));
}

export function validateName(name: string): string | undefined {
  const clean = cleanName(name);
  if (clean === "") return "Nhập tên danh mục.";
  if (clean.length > CATEGORY_NAME_MAX) return `Tên danh mục tối đa ${CATEGORY_NAME_MAX} ký tự.`;
  return undefined;
}

/** `slug` empty means "generate from the name". */
export function validateSlug(slug: string, name: string): string | undefined {
  const value = slug.trim() === "" ? slugFromName(name) : slug.trim();
  if (value === "") return "Không tạo được đường dẫn từ tên này. Hãy nhập đường dẫn.";
  if (!SLUG_PATTERN.test(value)) return "Đường dẫn chỉ gồm chữ thường không dấu, chữ số và dấu gạch ngang, ví dụ: may-anh-ky-thuat-so.";
  return undefined;
}

/** The slug that will be stored: the typed one, else the one generated from the name. */
export function effectiveSlug(slug: string | undefined, name: string): string {
  return slug && slug.trim() !== "" ? slug.trim() : slugFromName(name);
}

export const SLUG_TAKEN_MESSAGE = (level: "category" | "subcategory") =>
  level === "category" ? "Đường dẫn này đã được dùng cho một danh mục khác. Hãy chọn đường dẫn khác." : "Đường dẫn này đã được dùng cho một danh mục con khác trong cùng danh mục. Hãy chọn đường dẫn khác.";
