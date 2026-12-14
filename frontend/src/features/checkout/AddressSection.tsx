"use client";

import { useState } from "react";
import { setDefaultAddress } from "@/lib/api";
import type { Address } from "@/lib/models/identity";
import { AddressDialog } from "./AddressDialog";
import { AddressBadges, DeleteAddressDialog, addressLine } from "./addressDisplay";
import { SectionCard } from "./SectionCard";

interface AddressSectionProps {
  addresses: Address[];
  selectedId: string | undefined;
  onSelect: (id: string) => void;
  /** After deleting the selected address the customer must choose again. */
  onDeleted: (id: string) => void;
}

type DialogState = { kind: "closed" } | { kind: "form"; address?: Address } | { kind: "delete"; address: Address };

export function AddressSection({ addresses, selectedId, onSelect, onDeleted }: AddressSectionProps) {
  const [dialog, setDialog] = useState<DialogState>({ kind: "closed" });
  const close = () => setDialog({ kind: "closed" });

  return (
    <SectionCard
      number={1}
      id="checkout-address"
      title="Địa chỉ giao hàng"
      aside={
        addresses.length > 0 ? (
          <button type="button" onClick={() => setDialog({ kind: "form" })} aria-label="+ Thêm địa chỉ mới" className="min-h-10 shrink-0 whitespace-nowrap rounded-tile px-3 text-sm font-semibold text-lagoon hover:bg-lagoon-soft">
            <span aria-hidden="true">+ Thêm <span className="hidden md:inline">địa chỉ </span>mới</span>
          </button>
        ) : undefined
      }
    >
      {addresses.length === 0 ? (
        <div className="rounded-tile border-2 border-dashed border-line px-4 py-6 text-center">
          <p className="font-medium">Bạn chưa có địa chỉ giao hàng nào</p>
          <p className="mt-1 text-sm text-ink-soft">Thêm một địa chỉ để chúng tôi biết nơi giao hàng.</p>
          <button type="button" onClick={() => setDialog({ kind: "form" })} className="mt-4 min-h-11 rounded-tile bg-lagoon px-5 text-sm font-semibold text-shell hover:bg-lagoon-deep">
            Thêm địa chỉ mới
          </button>
        </div>
      ) : (
        <fieldset>
          <legend className="sr-only">Chọn địa chỉ giao hàng</legend>
          {selectedId === undefined && <p role="status" className="mb-3 rounded-tile bg-amber-soft px-3 py-2 text-sm font-medium text-amber-deep">Hãy chọn một địa chỉ giao hàng để tiếp tục.</p>}
          <ul className="grid gap-3 md:grid-cols-2">
            {addresses.map((a) => {
              const selected = a.id === selectedId;
              return (
                <li key={a.id} data-testid="address-card" className={`flex flex-col rounded-tile border-2 ${selected ? "border-lagoon bg-lagoon-soft/50" : "border-line"}`}>
                  <label className="flex flex-1 cursor-pointer gap-3 p-3.5 has-[:focus-visible]:outline has-[:focus-visible]:outline-[3px] has-[:focus-visible]:outline-lagoon has-[:focus-visible]:-outline-offset-2">
                    <input type="radio" name="delivery-address" value={a.id} checked={selected} onChange={() => onSelect(a.id)} className="mt-1 size-5 shrink-0 accent-lagoon" />
                    <span className="min-w-0 text-sm">
                      <span className="flex flex-wrap items-center gap-2">
                        <span className="font-semibold">{a.recipient}</span>
                        <span className="text-ink-soft">{a.phone}</span>
                      </span>
                      <span className="mt-0.5 block text-ink-soft">{addressLine(a)}</span>
                      <span className="mt-2 block">
                        <AddressBadges address={a} />
                      </span>
                    </span>
                  </label>
                  <div className="flex flex-wrap gap-1 border-t border-line/70 px-2 py-1">
                    <button type="button" onClick={() => setDialog({ kind: "form", address: a })} aria-label={`Sửa địa chỉ của ${a.recipient}, ${a.label}`} className="min-h-10 rounded-tile px-3 text-sm font-semibold text-lagoon hover:bg-lagoon-soft">
                      Sửa
                    </button>
                    <button type="button" onClick={() => setDialog({ kind: "delete", address: a })} aria-label={`Xóa địa chỉ của ${a.recipient}, ${a.label}`} className="min-h-10 rounded-tile px-3 text-sm font-semibold text-sale-deep hover:bg-sale-soft">
                      Xóa
                    </button>
                    {!a.isDefault && (
                      <button type="button" onClick={() => void setDefaultAddress(a.id)} aria-label={`Đặt địa chỉ của ${a.recipient}, ${a.label} làm mặc định`} className="ml-auto min-h-10 rounded-tile px-3 text-sm font-medium text-ink-soft hover:bg-mist">
                        Đặt làm mặc định
                      </button>
                    )}
                  </div>
                </li>
              );
            })}
          </ul>
        </fieldset>
      )}

      {dialog.kind === "form" && (
        <AddressDialog
          address={dialog.address}
          onClose={close}
          onSaved={(saved) => {
            close();
            onSelect(saved.id);
          }}
        />
      )}
      {dialog.kind === "delete" && (
        <DeleteAddressDialog
          address={dialog.address}
          note={dialog.address.id === selectedId ? "Đây là địa chỉ đang chọn. Sau khi xóa, bạn cần chọn lại địa chỉ giao hàng." : undefined}
          onClose={close}
          onDeleted={onDeleted}
        />
      )}
    </SectionCard>
  );
}
