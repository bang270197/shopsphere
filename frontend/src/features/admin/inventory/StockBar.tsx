import { INVENTORY_ADMIN } from "@/lib/labels/admin";
import type { StockStatus } from "@/lib/stock";

const FILL: Record<StockStatus, string> = { IN_STOCK: "bg-green-deep", LOW_STOCK: "bg-marigold", OUT_OF_STOCK: "bg-sale" };

/**
 * One SKU's shelf as a bar: the solid part is what can be sold (coloured by its status), the striped part is held for
 * orders that have not shipped. The full width is the on-hand quantity.
 */
export function StockBar({ onHand, reserved, available, status }: { onHand: number; reserved: number; available: number; status: StockStatus }) {
  const pct = (n: number) => (onHand > 0 ? Math.min(100, (n / onHand) * 100) : 0);
  return (
    <div role="img" aria-label={INVENTORY_ADMIN.barLabel(available, reserved)} className="flex h-1.5 w-full overflow-hidden rounded-full bg-line">
      <span className={FILL[status]} style={{ width: `${pct(available)}%` }} />
      <span className="hold-stripes" style={{ width: `${pct(reserved)}%` }} />
    </div>
  );
}
