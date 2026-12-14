import type { ArtIcon, ProductImage, SpecRow, Tone } from "./catalog";
import type { Permission, Staff, StaffRole } from "./staff";
import type { Order, OrderStatus, OrderTabCounts, PaymentMethod, PaymentStatus } from "./order";

/** One stock-keeping unit's figures, as the inventory screen (0020) and the dashboard both read them. */
export interface InventorySku {
  productId: string;
  variantSku?: string;
  sku: string;
  onHand: number;
  /** Units held by active reservations. */
  reserved: number;
  /** onHand minus reserved, never below 0. */
  available: number;
}

/** What `dashboardStats` needs of a product. `hidden` arrives with the mutable catalog (0018/0019); absent means visible. */
export interface DashboardProduct {
  id: string;
  hidden?: boolean;
}

/**
 * Category management (0018), draft contract. Staff address a category by its stable `id` (the slug can be edited);
 * the storefront only ever sees slugs. `productCount` counts every product filed under it, hidden ones included.
 */
export interface AdminSubcategory {
  id: string;
  slug: string;
  name: string;
  /** Hidden by staff; the storefront then drops it, its listing and its products. */
  hidden: boolean;
  productCount: number;
}

export interface AdminCategory extends AdminSubcategory {
  tone: Tone;
  icon: ArtIcon;
  children: AdminSubcategory[];
}

/** What staff type into the category form. An empty `slug` is generated from the name. */
export interface CategoryInput {
  name: string;
  slug?: string;
  /** Top-level categories only. */
  tone?: Tone;
  icon?: ArtIcon;
}

export type CategoryUpdate = Partial<CategoryInput>;

/** Field-level messages carried in `details.fields` of a `VALIDATION_FAILED` or `SLUG_TAKEN` error. */
export interface CategoryFieldErrors {
  fields: Partial<Record<"name" | "slug" | "tone" | "icon", string>>;
}

/** Why a category cannot be deleted; `details` of `CATEGORY_NOT_EMPTY`. */
export interface CategoryNotEmptyDetails {
  subcategories: number;
  products: number;
}

export interface StatusCount {
  status: OrderStatus;
  count: number;
}

export interface DayCount {
  /** `YYYY-MM-DD` in store time (Vietnam). */
  date: string;
  count: number;
}

export interface DashboardStats {
  /** Every order, whatever its status. */
  totalOrders: number;
  /** Status CONFIRMED: confirmed, staff have not started preparing. */
  awaitingProcessing: number;
  /** Status SHIPPED. */
  inDelivery: number;
  totalProducts: number;
  hiddenProducts: number;
  /** SKUs whose available units are 1 to 4. */
  lowStockSkus: number;
  /** SKUs whose available units are 0. */
  outOfStockSkus: number;
  /** Only statuses that have orders, in lifecycle order. */
  byStatus: StatusCount[];
  /** Orders placed per day for the last 14 days, oldest first, today last (zero days included). */
  perDay: DayCount[];
}

/**
 * Product management (0019), draft contract. Staff address a product by its `id` (the slug is editable) and a category
 * by its stable category id (see `AdminCategory.id`). Variants are identified by their SKU, which never changes.
 */

/** Why a stock figure moved. `INITIAL` is written by product creation (0019); 0020 adds the adjustment reasons and the system ones. */
export type StockMovementReason = "INITIAL" | "RESTOCK" | "STOCKTAKE" | "DAMAGE" | "OTHER" | "SHIPPED";

/** One immutable line of a SKU's stock history. `before` and `after` are on-hand units. */
export interface StockMovement {
  id: string;
  /** ISO timestamp. */
  at: string;
  productId: string;
  /** The SKU the units belong to: the variant's, or the product's own. */
  sku: string;
  variantSku?: string;
  before: number;
  after: number;
  delta: number;
  reason: StockMovementReason;
  note?: string;
  /** Name of the staff member (or "Hệ thống"). */
  by: string;
  orderCode?: string;
}

/**
 * Inventory management (0020), draft contract. A stock-keeping unit is a product without variants (its own SKU) or one
 * active variant; inactive variants are not counted anywhere. `onHand` is physical stock (it falls only when an order
 * ships), `reserved` the units held by active reservations and `available = max(0, onHand - reserved)`.
 */
export type InventorySort = "available-asc" | "available-desc" | "on-hand-desc" | "name" | "sku";

export interface AdminInventoryQuery {
  /** Product name, brand, SKU or variant option; case and diacritics ignored. */
  q?: string;
  categoryId?: string;
  subcategoryId?: string;
  /** Reservation-aware status of the SKU (`getStockStatus` of its available units). */
  status?: AdminStockFilter;
  sort?: InventorySort;
  offset?: number;
  limit?: number;
}

export interface AdminInventoryRow {
  /** Stable key of the stock line: `productId` or `productId::variantSku`. */
  key: string;
  productId: string;
  variantSku?: string;
  sku: string;
  productName: string;
  brand: string;
  /** The variant's options, `{}` for a product without variants. */
  options: Record<string, string>;
  thumbnail: { alt: string; url?: string; tone: Tone; icon: ArtIcon };
  categoryId: string;
  categoryName: string;
  subcategoryName: string;
  /** Whether the storefront lists the product now. */
  listed: boolean;
  onHand: number;
  reserved: number;
  available: number;
  status: AdminStockFilter;
  /** Active holds on this SKU: orders and units (the units equal `reserved`). */
  holds: { orders: number; units: number };
}

/** The warning figures over every active SKU, whatever the filters; the dashboard shows the same `low` and `out`. */
export interface InventorySummary {
  skus: number;
  ok: number;
  low: number;
  out: number;
  onHandUnits: number;
  reservedUnits: number;
}

export interface AdminInventoryPage {
  items: AdminInventoryRow[];
  /** Matches of the filters, before paging. */
  total: number;
  summary: InventorySummary;
}

/** How a stock quantity is being changed: set the physical count (stock-take) or add/remove a number of units. */
export type StockAdjustMode = "SET" | "DELTA";
/** The reasons staff can pick; `INITIAL` and `SHIPPED` are written by the system. */
export type StockAdjustReason = "RESTOCK" | "STOCKTAKE" | "DAMAGE" | "OTHER";

export interface StockAdjustmentInput {
  sku: string;
  mode: StockAdjustMode;
  /** `SET`: the new on-hand (integer, 0 or more). `DELTA`: units added (positive) or removed (negative); never 0. */
  quantity: number;
  reason: StockAdjustReason;
  note?: string;
}

/** Field-level messages of a `VALIDATION_FAILED` adjustment: keys `sku quantity reason note`. */
export interface StockFieldErrors {
  fields: Partial<Record<"sku" | "quantity" | "reason" | "note", string>>;
}

/** `details` of `BELOW_RESERVED`: the on-hand cannot fall below the units held by active reservations. */
export interface BelowReservedDetails {
  reserved: number;
  onHand: number;
  /** The on-hand the request would have produced. */
  requested: number;
}

/** What `adjustStock` returns: the SKU as it reads now, and the movement it wrote. */
export interface StockAdjustmentResult {
  row: AdminInventoryRow;
  movement: StockMovement;
}

export interface StockMovementQuery {
  sku: string;
  limit?: number;
}

/** One active hold of units for an order: the lines of an order whose reservation is HELD. */
export interface StockReservation {
  orderCode: string;
  productId: string;
  variantSku?: string;
  sku: string;
  productName: string;
  options: Record<string, string>;
  quantity: number;
  /** How the customer pays: a Mock Payment hold, or cash on delivery. */
  paymentMethod: "MOCK_PAYMENT" | "COD";
  /** ISO. The end of a Mock Payment hold still awaiting payment; absent once paid, switched to COD or for COD. */
  expiresAt?: string;
  /** Whether the customer already paid (an online hold ends when the order ships or is cancelled). */
  paid: boolean;
  /** ISO: when the hold began (the inventory check accepted the order). */
  since: string;
  customerName: string;
}

export interface StockReservationQuery {
  sku?: string;
}

export type AdminProductSort = "name" | "price-asc" | "price-desc" | "newest";
export type AdminVisibilityFilter = "visible" | "hidden";
export type AdminStockFilter = "IN_STOCK" | "LOW_STOCK" | "OUT_OF_STOCK";

export interface AdminProductQuery {
  /** Name, brand, product SKU or any variant SKU; case and diacritics ignored. */
  q?: string;
  categoryId?: string;
  subcategoryId?: string;
  /** `hidden` means off the storefront for any reason (hidden itself, or in a hidden category). */
  visibility?: AdminVisibilityFilter;
  /** Reservation-aware stock status of the product (sum over its active SKUs). */
  stock?: AdminStockFilter;
  sort?: AdminProductSort;
  offset?: number;
  limit?: number;
}

export interface AdminProductRow {
  id: string;
  sku: string;
  slug: string;
  name: string;
  brand: string;
  thumbnail: { alt: string; url?: string; tone: Tone; icon: ArtIcon };
  categoryId: string;
  categoryName: string;
  subcategoryId: string;
  subcategoryName: string;
  price: number;
  salePrice?: number;
  /** Active variants; 0 for a product without variants. */
  variantCount: number;
  /** Hidden by staff on the product itself. */
  hidden: boolean;
  /** Whether the storefront lists it now (not hidden, category and subcategory visible, something sellable). */
  listed: boolean;
  /** Not `hidden` itself but its category or subcategory is. */
  hiddenByCategory: boolean;
  onHand: number;
  reserved: number;
  available: number;
  stockStatus: AdminStockFilter;
  /** Active holds on it: orders and units. */
  reservations: { orders: number; units: number };
  createdAt: string;
}

export interface AdminProductPage {
  items: AdminProductRow[];
  /** Matches of the filters, before paging. */
  total: number;
}

export interface AdminVariant {
  sku: string;
  options: Record<string, string>;
  price: number;
  salePrice?: number;
  active: boolean;
  /** On-hand units now. */
  onHand: number;
  imageIndex?: number;
  /** Orders that contain it (any status) and units held by active reservations. In use means it cannot be removed. */
  usage: { orders: number; reserved: number };
}

export interface AdminProduct {
  id: string;
  sku: string;
  slug: string;
  name: string;
  brand: string;
  categoryId: string;
  subcategoryId: string;
  shortDescription: string;
  description: string;
  specs: SpecRow[];
  images: ProductImage[];
  price: number;
  salePrice?: number;
  variants: AdminVariant[];
  /** On-hand units of the product's own stock line (no variants), or the sum of its variants. */
  onHand: number;
  hidden: boolean;
  listed: boolean;
  hiddenByCategory: boolean;
  createdAt: string;
  /** Orders containing the product (any status), and its active holds. */
  usage: { orders: number };
  reservations: { orders: number; units: number };
}

export interface VariantInput {
  sku: string;
  /** One value per option group; every variant has the same groups. */
  options: Record<string, string>;
  /** Absent: the product's price. */
  price?: number;
  salePrice?: number;
  /** Absent: active. */
  active?: boolean;
  /** Initial on-hand, used only when the SKU is new; ignored for an existing variant (inventory adjusts it, 0020). */
  stock?: number;
  imageIndex?: number;
}

/** What staff type into the product form. An empty `slug` is generated from the name. */
export interface ProductInput {
  name: string;
  slug?: string;
  brand: string;
  categoryId: string;
  subcategoryId: string;
  /** The product SKU: required on create, read-only afterwards (a different value on update is refused). */
  sku?: string;
  shortDescription?: string;
  description: string;
  specs: SpecRow[];
  images: ProductImage[];
  /** Integer VND. */
  price: number;
  /** Integer VND, below `price`; absent means no sale price. */
  salePrice?: number;
  /** Initial on-hand of a product without variants (create only; later changes are inventory adjustments, 0020). */
  stock?: number;
  /** Absent or empty: the product has no variants and one stock line on its own SKU. */
  variants?: VariantInput[];
}

/**
 * Field-level messages carried in `details.fields` of a `VALIDATION_FAILED`, `SKU_TAKEN` or `SLUG_TAKEN` error. Keys:
 * `name slug brand category subcategory sku shortDescription description price salePrice stock images variants`, and per
 * row `images.N.url`, `images.N.alt`, `specs.N.label`, `specs.N.value`, `variants.N.sku|price|salePrice|stock`.
 */
export interface ProductFieldErrors {
  fields: Record<string, string>;
  /** Variant SKUs that cannot be removed because orders or holds contain them. */
  variantsInUse?: string[];
}

// ---------------------------------------------------------------- orders (0021)

/** Back-office order list filters (0021); every field optional, combined with AND. */
export interface AdminOrderQuery {
  /** Order code, customer name or phone (the account's or the delivery recipient's); case, diacritics, spaces and dots ignored. */
  q?: string;
  status?: OrderStatus;
  /** The payment status staff are shown for the order (see `shownPaymentStatus`). */
  paymentStatus?: PaymentStatus;
  paymentMethod?: PaymentMethod;
  /** First and last placement day included, ISO `YYYY-MM-DD` (store time). */
  from?: string;
  to?: string;
  offset?: number;
  limit?: number;
}

/** Who ordered: the account holder as the shop knows them. */
export interface AdminOrderCustomer {
  name: string;
  phone: string;
  email?: string;
}

/** An order as back-office staff read it: the stored order plus its customer. */
export interface AdminOrder {
  order: Order;
  customer: AdminOrderCustomer;
}

export interface AdminOrderPage {
  /** Newest first, after filters, limited to the requested page. */
  items: AdminOrder[];
  /** Orders matching every filter, before paging. */
  total: number;
  /** Per-status counts under every filter except the status filter (the chips). */
  counts: OrderTabCounts;
  /** Every order in the shop, whatever the filters (tells "no orders yet" from "no match"). */
  overall: number;
  /** Orders left out because their stored snapshot failed verification. */
  unverified: number;
}

export type StaffCancelReason = "OUT_OF_STOCK" | "CUSTOMER_REQUEST" | "UNREACHABLE" | "OTHER";

/** What staff send to cancel an order; `expectedStatus` is the status the screen showed (stale-state refusal). */
export interface StaffCancelInput {
  reason: StaffCancelReason;
  /** Required with `OTHER`, optional otherwise. */
  note?: string;
  expectedStatus: OrderStatus;
}

export interface StaffCancelFieldErrors {
  fields: Partial<Record<"reason" | "note", string>>;
}

// ---------------------------------------------------------------- fulfilment (0022)

/** The four lists of the work board, in the order an order passes through them. */
export type FulfilmentTab = "prepare" | "processing" | "shipping" | "recent";

/** One order on the work board. `since` is when it entered its current status (what the waiting time counts from). */
export interface FulfilmentItem {
  order: Order;
  customer: AdminOrderCustomer;
  /** ISO timestamp. */
  since: string;
}

export interface FulfilmentBoard {
  /** Oldest waiting first (FIFO); `recent` is newest first. */
  lists: Record<FulfilmentTab, FulfilmentItem[]>;
  counts: Record<FulfilmentTab, number>;
  /** Orders left out because their stored snapshot failed verification. */
  unverified: number;
  /** Epoch ms the board was computed at (the adapter clock): waiting times count to this instant. */
  asOf: number;
}

/**
 * What staff type at handover (and when editing the shipping information later). Everything is stored exactly as typed
 * (trimmed): the app never generates a carrier, a tracking code or a date. `expectedStatus` is the status the screen showed.
 */
export interface ShippingFormInput {
  carrier: string;
  trackingCode: string;
  /** ISO date `YYYY-MM-DD`, empty or absent for none. Not in the past (store day) when new or changed. */
  estimatedDelivery?: string;
  /** Back-office note, not shown to the customer. */
  note?: string;
}

/** Field-level messages of a `VALIDATION_FAILED` fulfilment step. */
export interface ShippingFieldErrors {
  fields: Partial<Record<"carrier" | "trackingCode" | "estimatedDelivery" | "note" | "codCollected", string>>;
}

export interface CompleteDeliveryInput {
  /** Staff ticked "Đã thu tiền COD". Required for a COD order whose payment is still pending; ignored otherwise. */
  codCollected?: boolean;
}

// ---------------------------------------------------------------- staff accounts and permissions (0023)

/** What kind of change a history entry records. */
export type StaffChangeKind = "PROFILE" | "ROLE" | "PERMISSIONS" | "STATUS";

/** One entry of an account's change history: who changed what and when. Entries are immutable and kept newest first by the adapter. */
export interface StaffChange {
  id: string;
  /** The account that was changed. */
  staffId: string;
  kind: StaffChangeKind;
  /** ISO timestamp (adapter clock). */
  at: string;
  /** Who made the change: the signed-in staff member at that moment (name kept as it was then). */
  byId: string;
  byName: string;
  /** `ROLE`: the role before and after. */
  fromRole?: StaffRole;
  toRole?: StaffRole;
  /** `PERMISSIONS`: what was granted and what was taken away (also set by a role change, which resets the set). */
  added?: Permission[];
  removed?: Permission[];
  /** `STATUS`: the new state. */
  active?: boolean;
  /** `PROFILE`: which fields changed. */
  fields?: ("name" | "phone")[];
}

export interface StaffListQuery {
  /** Matches name or email, ignoring case and Vietnamese diacritics. */
  q?: string;
  role?: StaffRole;
  active?: boolean;
}

export interface StaffListResult {
  items: Staff[];
  /** Accounts matching the query. */
  total: number;
  /** Every account, whatever the query. */
  overall: number;
}

/** What an Admin may edit on an account: the email is the sign-in identity and cannot change. */
export interface StaffProfileInput {
  name: string;
  phone: string;
}

export interface StaffProfileFieldErrors {
  fields: Partial<Record<"name" | "phone", string>>;
}
