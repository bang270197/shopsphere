"use client";

import { useState } from "react";
import { Dialog } from "@/components/Dialog";
import { deleteCategory, resetCatalogToSeed } from "@/lib/api";
import { ApiError } from "@/lib/api/errors";
import { CATEGORY_ADMIN } from "@/lib/labels/admin";
import type { AdminCategory, AdminSubcategory, CategoryNotEmptyDetails } from "@/lib/models/admin";

const T = CATEGORY_ADMIN;
const quiet = "min-h-11 rounded-tile border-2 border-line px-5 text-sm font-semibold hover:bg-mist";
const strong = "min-h-11 rounded-tile bg-lagoon px-6 text-sm font-semibold text-shell hover:bg-lagoon-deep disabled:opacity-70";
const danger = "min-h-11 rounded-tile bg-sale px-6 text-sm font-semibold text-shell hover:bg-sale-deep disabled:opacity-70";

function notEmpty(target: AdminCategory | AdminSubcategory): CategoryNotEmptyDetails {
  return { subcategories: "children" in target ? target.children.length : 0, products: target.productCount };
}

/**
 * Delete flow. An empty category is deleted after a confirmation. One with subcategories or products cannot be deleted:
 * the dialog explains why and offers to hide it instead (the adapter enforces the same rule with `CATEGORY_NOT_EMPTY`).
 */
export function DeleteCategoryDialog({
  target,
  onClose,
  onDeleted,
  onHide,
}: {
  target: AdminCategory | AdminSubcategory;
  onClose: () => void;
  onDeleted: (name: string) => void;
  onHide: (target: AdminCategory | AdminSubcategory) => void;
}) {
  const initial = notEmpty(target);
  const [blocked, setBlocked] = useState<CategoryNotEmptyDetails | null>(initial.subcategories > 0 || initial.products > 0 ? initial : null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function confirm() {
    setBusy(true);
    setError(null);
    try {
      await deleteCategory(target.id);
      onDeleted(target.name);
      onClose();
    } catch (e) {
      setBusy(false);
      if (e instanceof ApiError && e.code === "CATEGORY_NOT_EMPTY") setBlocked(e.details as CategoryNotEmptyDetails);
      else setError(e instanceof ApiError ? e.message : T.toast.failed);
    }
  }

  if (blocked) {
    const parts = [blocked.subcategories > 0 ? T.delete.blockedChildren(blocked.subcategories) : null, blocked.products > 0 ? T.delete.blockedProducts(blocked.products) : null].filter(Boolean);
    return (
      <Dialog open onClose={onClose} title={T.delete.blockedTitle(target.name)}>
        <p className="text-sm">{T.delete.blockedLead}</p>
        <ul className="mt-2 flex flex-wrap gap-2">
          {parts.map((part) => (
            <li key={part} className="rounded-full bg-amber-soft px-3 py-1 text-sm font-semibold text-amber-deep">
              {part}
            </li>
          ))}
        </ul>
        <p className="mt-3 text-sm leading-6 text-ink-soft">{T.delete.blockedAdvice}</p>
        <div className="mt-5 flex flex-col-reverse gap-3 md:flex-row md:justify-end">
          <button type="button" onClick={onClose} className={quiet}>
            {T.delete.close}
          </button>
          {!target.hidden && (
            <button
              type="button"
              onClick={() => {
                onHide(target);
                onClose();
              }}
              className={strong}
            >
              {T.delete.hideInstead}
            </button>
          )}
        </div>
      </Dialog>
    );
  }

  return (
    <Dialog open onClose={onClose} title={T.delete.confirmTitle(target.name)}>
      <p className="text-sm">{T.delete.confirmBody}</p>
      {error && (
        <p role="alert" className="mt-3 rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep">
          {error}
        </p>
      )}
      <div className="mt-5 flex flex-col-reverse gap-3 md:flex-row md:justify-end">
        <button type="button" onClick={onClose} className={quiet}>
          {T.delete.cancel}
        </button>
        <button type="button" disabled={busy} onClick={() => void confirm()} className={danger}>
          {T.delete.confirm}
        </button>
      </div>
    </Dialog>
  );
}

/** Confirmation before the sample data replaces every staff change (mock only). */
export function ResetCatalogDialog({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function confirm() {
    setBusy(true);
    setError(null);
    try {
      await resetCatalogToSeed();
      onDone();
      onClose();
    } catch (e) {
      setBusy(false);
      setError(e instanceof ApiError ? e.message : T.toast.failed);
    }
  }

  return (
    <Dialog open onClose={onClose} title={T.reset.confirmTitle}>
      <p className="text-sm leading-6">{T.reset.confirmBody}</p>
      {error && (
        <p role="alert" className="mt-3 rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep">
          {error}
        </p>
      )}
      <div className="mt-5 flex flex-col-reverse gap-3 md:flex-row md:justify-end">
        <button type="button" onClick={onClose} className={quiet}>
          {T.reset.cancel}
        </button>
        <button type="button" disabled={busy} onClick={() => void confirm()} className={danger}>
          {T.reset.confirm}
        </button>
      </div>
    </Dialog>
  );
}
