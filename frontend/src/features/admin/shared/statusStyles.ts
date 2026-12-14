import type { OrderStatus } from "@/lib/models/order";
import type { StockStatus } from "@/lib/stock";

/** Dot and text colours of the stock status words, shared by the products, inventory and (0021) order screens. */
export const STOCK_STYLE: Record<StockStatus, { dot: string; text: string }> = {
  IN_STOCK: { dot: "bg-green-deep", text: "text-green-deep" },
  LOW_STOCK: { dot: "bg-marigold", text: "text-amber-deep" },
  OUT_OF_STOCK: { dot: "bg-sale", text: "text-sale-deep" },
};

/** The left rail of an order row, by how far the order has got: waiting (marigold), on its way (lagoon), refused (sale), ended (slate). */
export const ORDER_RAIL: Record<OrderStatus, string> = {
  PENDING_INVENTORY: "border-l-marigold",
  PENDING_PAYMENT: "border-l-marigold",
  CONFIRMED: "border-l-lagoon",
  PROCESSING: "border-l-lagoon",
  SHIPPED: "border-l-lagoon",
  COMPLETED: "border-l-green-deep",
  CANCELLED: "border-l-slate-deep",
  EXPIRED: "border-l-slate-deep",
  REJECTED_OUT_OF_STOCK: "border-l-sale",
};

/** The dot of an order-status chip (same tones as the status badge). */
export const ORDER_DOT: Record<OrderStatus, string> = {
  PENDING_INVENTORY: "bg-marigold",
  PENDING_PAYMENT: "bg-marigold",
  CONFIRMED: "bg-lagoon",
  PROCESSING: "bg-lagoon",
  SHIPPED: "bg-lagoon",
  COMPLETED: "bg-green-deep",
  CANCELLED: "bg-slate-deep",
  EXPIRED: "bg-slate-deep",
  REJECTED_OUT_OF_STOCK: "bg-sale",
};
