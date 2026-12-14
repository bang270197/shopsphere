/**
 * Draft API contract for the catalog. These shapes are reviewed and pinned before the
 * backend `catalog` module is built from them; add fields here, not in screens.
 */

/** Visual tone of a category: picks tint + ink colors from the design tokens. */
export type Tone = "sky" | "indigo" | "teal" | "amber" | "rose" | "peach" | "green" | "slate";

/** Which pictogram the placeholder artwork draws. Real images replace this later. */
export type ArtIcon = "phone" | "laptop" | "audio" | "home" | "fashion" | "baby" | "health" | "book";

export interface Subcategory {
  slug: string;
  name: string;
}

export interface Category {
  slug: string;
  name: string;
  tone: Tone;
  icon: ArtIcon;
  children: Subcategory[];
}

export interface FlashSale {
  /** Units allotted to the flash-sale slot. */
  quota: number;
  /** Units already sold in the slot. */
  sold: number;
}

export interface ProductImage {
  alt: string;
  /** Real image path or URL; when absent the category placeholder artwork is drawn. */
  url?: string;
}

export interface SpecRow {
  label: string;
  value: string;
}

/** One purchasable combination, e.g. { "Màu sắc": "Bạc", "Dung lượng": "256GB" }. */
export interface ProductVariant {
  sku: string;
  options: Record<string, string>;
  /** Listed price in VND (integer). */
  price: number;
  salePrice?: number;
  stock: number;
  /** Index into the product's `images` shown when this variant is selected. */
  imageIndex?: number;
  /** Set to `false` by staff (0019) to stop selling the combination without deleting it; absent means active. */
  active?: boolean;
}

export interface Product {
  id: string;
  /** Stock-keeping unit; variants carry their own. */
  sku: string;
  slug: string;
  name: string;
  brand: string;
  categorySlug: string;
  /** Slug of one of the category's subcategories. */
  subcategorySlug: string;
  /** ISO date (YYYY-MM-DD) the product was listed; drives the "newest" sort. */
  createdAt: string;
  /** At least 3 images; the first is the card image. */
  images: ProductImage[];
  /** Optional one-or-two-line summary staff write (0019), shown under the name; plain text, line breaks kept. */
  shortDescription?: string;
  /** Plain text; line breaks are kept when shown. */
  description: string;
  specs: SpecRow[];
  /** Present for some products only. When set, `stock` is the sum of variant stock and `price`/`salePrice` are the cheapest variant's. */
  variants?: ProductVariant[];
  /** Listed price in VND (integer, no decimals). */
  price: number;
  /** Discounted price in VND; present only when lower than `price`. */
  salePrice?: number;
  /** Units sold to date; the popularity signal. */
  soldCount: number;
  /** Units on hand: 0 is out of stock, under 5 is low stock. */
  stock: number;
  /** Hand-picked for the home page "Sản phẩm nổi bật" section. */
  featured?: boolean;
  flashSale?: FlashSale;
  /**
   * Set by staff (0019) to take the product off the storefront; absent means visible. A product is also off the
   * storefront while its category or subcategory is hidden (0018). Existing orders are never affected.
   */
  hidden?: boolean;
}

export interface Page<T> {
  items: T[];
  total: number;
}

export type ProductSort = "popular" | "newest" | "price-asc" | "price-desc";

export type ProductAvailability = "in-stock" | "out-of-stock";

export interface ProductQuery {
  /** Free text; matches name, brand and category names, ignoring case and diacritics. */
  q?: string;
  categorySlug?: string;
  subcategorySlug?: string;
  /** Inclusive bounds on the effective price (sale price when set), in VND. */
  priceMin?: number;
  priceMax?: number;
  availability?: ProductAvailability;
  /** Omitted keeps catalog order. "popular" is units sold, highest first. */
  sort?: ProductSort;
  flashSaleOnly?: boolean;
  featuredOnly?: boolean;
  offset?: number;
  limit?: number;
}

/** Result counts used to render filter options; computed with the query's other filters applied. */
export interface ProductFacets {
  /** Matches per category slug, ignoring the category and subcategory filters. */
  categories: Record<string, number>;
  /** Matches per subcategory slug within `categorySlug`; empty when no category is set. */
  subcategories: Record<string, number>;
}
