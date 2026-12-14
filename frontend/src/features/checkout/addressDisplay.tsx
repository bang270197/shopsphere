"use client";

import type { ReactNode } from "react";
import { Dialog } from "@/components/Dialog";
import { deleteAddress } from "@/lib/api";
import type { Address } from "@/lib/models/identity";

/** The address as one line: street, ward, district, province. */
export function addressLine(a: Address): string {
  return `${a.street}, ${a.ward}, ${a.district}, ${a.province}`;
}

/** Label ("Nhà riêng") and default badge, shared by the checkout picker and the address book page. */
export function AddressBadges({ address }: { address: Address }) {
  return (
    <span className="flex flex-wrap gap-1.5">
      <span className="rounded-sm bg-marigold-soft px-1.5 py-0.5 text-xs font-semibold text-amber-deep">{address.label}</span>
      {address.isDefault && <span className="rounded-sm bg-lagoon-soft px-1.5 py-0.5 text-xs font-semibold text-lagoon-deep">Mặc định</span>}
    </span>
  );
}

/** Confirms and performs the deletion. `note` adds a warning line (checkout: the chosen address is going away). */
export function DeleteAddressDialog({ address, note, onClose, onDeleted }: { address: Address; note?: ReactNode; onClose: () => void; onDeleted: (id: string) => void }) {
  return (
    <Dialog open onClose={onClose} title="Xóa địa chỉ giao hàng">
      <p className="text-sm">
        Bạn muốn xóa địa chỉ của <strong>{address.recipient}</strong> ({address.label})?
      </p>
      <p className="mt-1 text-sm text-ink-soft">{addressLine(address)}</p>
      {note && <p className="mt-3 rounded-tile bg-amber-soft px-3 py-2 text-sm text-amber-deep">{note}</p>}
      <div className="mt-5 flex flex-col-reverse gap-3 md:flex-row md:justify-end">
        <button type="button" onClick={onClose} className="min-h-11 rounded-tile border-2 border-line px-5 text-sm font-semibold hover:bg-mist">
          Giữ lại
        </button>
        <button
          type="button"
          onClick={async () => {
            await deleteAddress(address.id);
            onDeleted(address.id);
            onClose();
          }}
          className="min-h-11 rounded-tile bg-sale px-6 text-sm font-semibold text-shell hover:bg-sale-deep"
        >
          Xóa địa chỉ
        </button>
      </div>
    </Dialog>
  );
}
