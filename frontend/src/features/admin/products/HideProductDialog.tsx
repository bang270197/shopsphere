"use client";

import { useState } from "react";
import { Dialog } from "@/components/Dialog";
import { setProductVisibility } from "@/lib/api";
import { ApiError } from "@/lib/api/errors";
import { PRODUCT_ADMIN } from "@/lib/labels/admin";

const T = PRODUCT_ADMIN.hideDialog;
const quiet = "min-h-11 rounded-tile border-2 border-line px-5 text-sm font-semibold hover:bg-mist";
const danger = "min-h-11 rounded-tile bg-sale px-6 text-sm font-semibold text-shell hover:bg-sale-deep disabled:opacity-70";

/**
 * Confirmation before a product leaves the storefront. It states how many active reservations the product has, because
 * those orders keep going: hiding never touches an order, only what new customers can find and buy.
 */
export function HideProductDialog({
  product,
  onClose,
  onHidden,
}: {
  product: { id: string; name: string; reservations: { orders: number; units: number } };
  onClose: () => void;
  onHidden: (product: { id: string; name: string }) => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const { orders, units } = product.reservations;

  async function confirm() {
    setBusy(true);
    setError(null);
    try {
      await setProductVisibility(product.id, true);
      onHidden(product);
      onClose();
    } catch (e) {
      setBusy(false);
      setError(e instanceof ApiError ? e.message : PRODUCT_ADMIN.toast.failed);
    }
  }

  return (
    <Dialog open onClose={onClose} title={T.title(product.name)}>
      <p className="text-sm leading-6">{T.lead}</p>
      <p className={`mt-3 rounded-tile px-3 py-2 text-sm font-medium ${orders > 0 ? "bg-amber-soft text-amber-deep" : "bg-mist text-ink-soft"}`} data-testid="hold-count">
        {orders > 0 ? T.holds(orders, units) : T.noHolds}
      </p>
      <p className="mt-3 text-sm leading-6 text-ink-soft">{T.carts}</p>
      {error && (
        <p role="alert" className="mt-3 rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep">
          {error}
        </p>
      )}
      <div className="mt-5 flex flex-col-reverse gap-3 md:flex-row md:justify-end">
        <button type="button" onClick={onClose} className={quiet}>
          {T.cancel}
        </button>
        <button type="button" disabled={busy} onClick={() => void confirm()} className={danger}>
          {busy ? T.busy : T.confirm}
        </button>
      </div>
    </Dialog>
  );
}
