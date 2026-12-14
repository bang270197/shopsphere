/**
 * Draft API contract for checkout, orders and payments (ticket 0010). The enum codes are technical
 * references only: customer screens show the Vietnamese labels from `lib/labels/vi.ts`.
 * Money is integer VND everywhere. The client never sends a price; it sends identifiers and intent.
 */
import type { ArtIcon, Tone } from "./catalog";

export const CURRENCY = "VND" as const;

export type OrderStatus =
  | "PENDING_INVENTORY"
  | "PENDING_PAYMENT"
  | "CONFIRMED"
  | "PROCESSING"
  | "SHIPPED"
  | "COMPLETED"
  | "CANCELLED"
  | "EXPIRED"
  | "REJECTED_OUT_OF_STOCK";

export type PaymentStatus = "PENDING" | "SUCCEEDED" | "EXPIRED" | "REFUNDED" | "PARTIALLY_REFUNDED";

export type PaymentMethod = "COD" | "MOCK_PAYMENT";

/** A failed attempt is not a payment status: the payment stays PENDING and the attempt is logged here. */
export type PaymentAttemptResult = "FAILED" | "SUCCEEDED" | "LATE_IGNORED";

export interface PaymentAttempt {
  /** ISO timestamp. */
  at: string;
  result: PaymentAttemptResult;
}

export interface Payment {
  method: PaymentMethod;
  status: PaymentStatus;
  /** Amount due, equal to the order total (integer VND). */
  amount: number;
  attempts: PaymentAttempt[];
  /** ISO timestamp the payment succeeded (online) or was collected (COD). */
  paidAt?: string;
  /** Set when the customer switched a pending online payment to COD. */
  switchedToCodAt?: string;
}

export interface Refund {
  at: string;
  /** Integer VND. */
  amount: number;
  reason: string;
}

export interface StatusChange {
  status: OrderStatus;
  at: string;
  /**
   * Who made the change: "Hệ thống", "Khách hàng" or the staff member's name (0021). Back-office only: customer screens never
   * read it (they say "Cửa hàng"). Absent on history written before actors were kept; the admin view then derives it.
   */
  by?: string;
}

/** Image reference carried by the snapshot so order screens never need the live catalog. */
export interface LineThumbnail {
  alt: string;
  /** Real image URL when the catalog has one; otherwise the placeholder artwork is drawn from tone + icon. */
  url?: string;
  tone: Tone;
  icon: ArtIcon;
}

/** What the client sends per line: identity and quantity only. */
export interface OrderLineInput {
  productId: string;
  variantSku?: string;
  quantity: number;
}

/** A line priced by the system. The same shape is frozen into the order as the price snapshot. */
export interface PricedLine {
  productId: string;
  variantSku?: string;
  /** Variant SKU when a variant was chosen, else the product SKU. */
  sku: string;
  name: string;
  options: Record<string, string>;
  thumbnail: LineThumbnail;
  /** List price per unit at the time. */
  listPrice: number;
  /** Price per unit the customer pays. */
  unitPrice: number;
  /** The sale price used; present only when a sale price lower than the list price applied. */
  salePriceApplied?: number;
  quantity: number;
  /** unitPrice x quantity. */
  lineTotal: number;
}

export type OrderLine = PricedLine;

export interface Quote {
  lines: PricedLine[];
  subtotal: number;
  shippingFee: number;
  /** Always 0 for now (no vouchers). */
  discount: number;
  total: number;
  currency: typeof CURRENCY;
  /** ISO timestamp. */
  quotedAt: string;
  /** Opaque fingerprint of the priced result; send it back with placeOrder so a price change is detected. Not a price. */
  quoteToken: string;
}

export interface ShippingAddressSnapshot {
  recipient: string;
  phone: string;
  label: string;
  street: string;
  ward: string;
  district: string;
  province: string;
  /** "street, ward, district, province" */
  fullAddress: string;
}

/** Only what staff supplied; nothing is ever generated. `method` is set at placement. */
export interface ShippingInfo {
  method: string;
  carrier?: string;
  trackingCode?: string;
  /** ISO date (YYYY-MM-DD). */
  estimatedDelivery?: string;
  /** Back-office only (0022): what staff wrote at handover. Customer screens never read it. */
  note?: string;
}

/** What staff did to an order besides moving its status (0022); listed in the admin history with the actor. */
export type OrderActivityKind = "SHIPPING_EDITED" | "COD_COLLECTED";

export interface OrderActivity {
  kind: OrderActivityKind;
  /** ISO timestamp. */
  at: string;
  /** The staff member's name. Back-office only. */
  by: string;
  /** For `SHIPPING_EDITED`: which fields changed, from and to (what staff typed, nothing generated). */
  detail?: string;
}

/** NONE: nothing held (yet, or rejected). HELD: quantity reserved. RELEASED: back to available. CONVERTED: became the onHand decrement at SHIPPED. */
export type ReservationState = "NONE" | "HELD" | "RELEASED" | "CONVERTED";

export interface StockShortage {
  productId: string;
  variantSku?: string;
  name: string;
  requested: number;
  available: number;
}

export interface Order {
  /** "SS" + yyyymmdd + 4 digits. */
  code: string;
  userId: string;
  status: OrderStatus;
  /** ISO timestamps. */
  placedAt: string;
  updatedAt: string;
  statusHistory: StatusChange[];

  // Immutable price snapshot (sealed): the confirmation page renders exactly this.
  lines: OrderLine[];
  subtotal: number;
  shippingFee: number;
  discount: number;
  total: number;
  currency: typeof CURRENCY;
  shippingAddress: ShippingAddressSnapshot;
  seal: string;

  shipping?: ShippingInfo;
  /** Staff actions that are not status changes (shipping edits, COD collection), oldest first. Absent when there are none. */
  activity?: OrderActivity[];
  payment: Payment;
  refunds: Refund[];

  reservation: ReservationState;
  /** End of the Mock Payment hold (15 min after placement, never extended). Absent once paid, switched to COD, or released. */
  expiresAt?: string;
  /** When the asynchronous inventory check completes; present only while PENDING_INVENTORY. */
  inventoryCheckAt?: string;
  /** Why REJECTED_OUT_OF_STOCK: requested vs available per line. */
  shortages?: StockShortage[];

  /** Set once the ordered lines have been taken out of the customer's cart (after the inventory check accepted the order). Keyed per order, never reset. */
  cartCleared?: boolean;

  cancelReason?: string;
  cancelledAt?: string;
  cancelledBy?: "customer" | "staff";
  expiredReason?: "HOLD_LAPSED";
}

export type PlaceOrderInput = {
  lines: OrderLineInput[];
  addressId: string;
  paymentMethod: PaymentMethod;
  /** Fingerprint of the quote the customer saw; a mismatch returns PRICE_CHANGED. */
  quoteToken?: string;
  /** Repeating a request with the same key returns the first order instead of creating another. */
  idempotencyKey?: string;
};

export interface QuoteInput {
  lines: OrderLineInput[];
  addressId?: string;
}

/** Staff-supplied fields; empty or absent stays absent. */
export interface AdvanceInput {
  carrier?: string;
  trackingCode?: string;
  /** ISO date (YYYY-MM-DD). */
  estimatedDelivery?: string;
  /** Back-office note written at handover (0022). */
  note?: string;
  /** Used when staff cancel. */
  reason?: string;
}

export type CommerceErrorCode =
  | "UNAUTHENTICATED"
  | "INVALID_CREDENTIALS"
  | "EMAIL_TAKEN"
  | "PHONE_TAKEN"
  | "VALIDATION_FAILED"
  | "EMPTY_ORDER"
  | "INVALID_QUANTITY"
  | "PRODUCT_NOT_FOUND"
  | "VARIANT_NOT_FOUND"
  | "OUT_OF_STOCK"
  | "PRICE_CHANGED"
  | "INVALID_ADDRESS"
  | "INVALID_PAYMENT_METHOD"
  | "ORDER_NOT_FOUND"
  | "ILLEGAL_TRANSITION"
  | "INVALID_REFUND"
  | "SNAPSHOT_TAMPERED"
  /** Signed in as staff but without the permission the operation needs (0017). */
  | "FORBIDDEN"
  /** A category or subcategory with the same slug already exists among its siblings (0018). */
  | "SLUG_TAKEN"
  /** A product or variant SKU is already used by another stock-keeping unit (0019). */
  | "SKU_TAKEN"
  /** A category that still has subcategories or products cannot be deleted; hide it instead (0018). */
  | "CATEGORY_NOT_EMPTY"
  /** The staff account is deactivated (0017). */
  | "ACCOUNT_DISABLED"
  /** An adjustment would leave the on-hand below the units held by active reservations (0020). */
  | "BELOW_RESERVED"
  /** The change would leave no active Admin (0023). */
  | "LAST_ADMIN"
  /** Staff cannot deactivate themselves, change their own role or remove their own staff.manage (0023). */
  | "CANNOT_MODIFY_SELF";

export interface OutOfStockDetails {
  lines: StockShortage[];
}
export interface PriceChangedDetails {
  /** The freshly computed quote the customer must review. */
  quote: Quote;
}
export interface ValidationDetails {
  /** Field name to Vietnamese message. */
  fields: Record<string, string>;
}
export interface IllegalTransitionDetails {
  from: OrderStatus;
  to: OrderStatus | "PAYMENT";
}

/** Filters for the customer's order list (ticket 0013). All optional; combined with AND. */
export interface OrderListQuery {
  /** Order code, partial and case-insensitive; whitespace is ignored. */
  q?: string;
  /** Order statuses to include (empty or absent: every status). */
  statuses?: OrderStatus[];
  /** Payment statuses to include, matched against the payment status the customer is shown (empty or absent: any). */
  paymentStatuses?: PaymentStatus[];
  /** First day included, ISO date `YYYY-MM-DD` (store time, Vietnam). */
  from?: string;
  /** Last day included, ISO date `YYYY-MM-DD` (store time, Vietnam); `from` must not be after it. */
  to?: string;
  /** Orders to skip (default 0). */
  offset?: number;
  /** Orders to return (default 10). */
  limit?: number;
}

/**
 * How many orders each tab would show. `byStatus` counts every status 1:1 (the three statuses without a tab are
 * counted too); `all` is every status. Counts apply every filter except the status filter, so a tab never promises
 * more than it shows.
 */
export interface OrderTabCounts {
  all: number;
  byStatus: Record<OrderStatus, number>;
}

export interface OrderListResult {
  /** Newest first (by `placedAt`), after filters, limited to the requested page. */
  items: Order[];
  /** Orders matching every filter, before paging. */
  total: number;
  tabCounts: OrderTabCounts;
  /** All of the customer's verified orders regardless of filters (tells "no orders yet" from "no match"). */
  overall: number;
  /** Orders left out because their stored snapshot failed verification (never silently counted as normal). */
  unverified: number;
}
