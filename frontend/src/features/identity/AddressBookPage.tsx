"use client";

import { useCallback, useState } from "react";
import { Toast, type ToastData } from "@/components/Toast";
import { AddressDialog } from "@/features/checkout/AddressDialog";
import { AddressBadges, DeleteAddressDialog, addressLine } from "@/features/checkout/addressDisplay";
import { setDefaultAddress } from "@/lib/api";
import type { Address } from "@/lib/models/identity";
import { useAddressBook } from "./useSession";

type DialogState = { kind: "closed" } | { kind: "form"; address?: Address } | { kind: "delete"; address: Address };

/** Quản lý địa chỉ giao hàng: the checkout address book (same dialog, same validation) as a full page. */
export function AddressBookPage() {
  const addresses = useAddressBook();
  const [dialog, setDialog] = useState<DialogState>({ kind: "closed" });
  const [toast, setToast] = useState<ToastData | null>(null);
  const close = () => setDialog({ kind: "closed" });
  const closeToast = useCallback(() => setToast(null), []);
  const notify = (title: string) => setToast({ id: Date.now(), title });

  const add = (
    <button type="button" onClick={() => setDialog({ kind: "form" })} className="min-h-11 rounded-tile bg-lagoon px-5 text-sm font-semibold text-shell hover:bg-lagoon-deep">
      Thêm địa chỉ mới
    </button>
  );

  return (
    <section aria-labelledby="addresses-title" className="rounded-slot bg-shell ring-1 ring-line">
      <header className="flex flex-wrap items-center justify-between gap-3 border-b border-line p-4 md:p-6">
        <div>
          <h1 id="addresses-title" className="font-display text-2xl font-bold tracking-tight">
            Địa chỉ giao hàng
          </h1>
          <p className="mt-0.5 text-sm text-ink-soft">{addresses.length > 0 ? `${addresses.length} địa chỉ đã lưu. Địa chỉ mặc định được chọn sẵn khi thanh toán.` : "Lưu địa chỉ để chọn nhanh khi thanh toán."}</p>
        </div>
        {addresses.length > 0 && add}
      </header>

      <div className="p-4 md:p-6">
        {addresses.length === 0 ? (
          <div className="rounded-tile border-2 border-dashed border-line px-4 py-10 text-center">
            <p className="font-medium">Bạn chưa có địa chỉ giao hàng nào</p>
            <p className="mx-auto mt-1 max-w-[40ch] text-sm text-ink-soft">Thêm một địa chỉ để chúng tôi biết nơi giao hàng.</p>
            <div className="mt-4">{add}</div>
          </div>
        ) : (
          <ul className="grid gap-3 lg:grid-cols-2">
            {addresses.map((a) => (
              <li key={a.id} data-testid="address-card" className={`flex flex-col rounded-tile border-2 ${a.isDefault ? "border-lagoon bg-lagoon-soft/40" : "border-line"}`}>
                <div className="flex-1 p-3.5 text-sm">
                  <p className="flex flex-wrap items-center gap-x-3 gap-y-0.5">
                    <span className="font-semibold">{a.recipient}</span>
                    <span className="text-ink-soft">{a.phone}</span>
                  </p>
                  <p className="mt-0.5 text-ink-soft">{addressLine(a)}</p>
                  <div className="mt-2">
                    <AddressBadges address={a} />
                  </div>
                </div>
                <div className="flex flex-wrap gap-1 border-t border-line/70 px-2 py-1">
                  <button type="button" onClick={() => setDialog({ kind: "form", address: a })} aria-label={`Sửa địa chỉ của ${a.recipient}, ${a.label}`} className="min-h-10 rounded-tile px-3 text-sm font-semibold text-lagoon hover:bg-lagoon-soft">
                    Sửa
                  </button>
                  <button type="button" onClick={() => setDialog({ kind: "delete", address: a })} aria-label={`Xóa địa chỉ của ${a.recipient}, ${a.label}`} className="min-h-10 rounded-tile px-3 text-sm font-semibold text-sale-deep hover:bg-sale-soft">
                    Xóa
                  </button>
                  {!a.isDefault && (
                    <button
                      type="button"
                      onClick={async () => {
                        await setDefaultAddress(a.id);
                        notify("Đã đặt làm địa chỉ mặc định");
                      }}
                      aria-label={`Đặt địa chỉ của ${a.recipient}, ${a.label} làm mặc định`}
                      className="ml-auto min-h-10 rounded-tile px-3 text-sm font-medium text-ink-soft hover:bg-mist"
                    >
                      Đặt làm mặc định
                    </button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>

      {dialog.kind === "form" && (
        <AddressDialog
          address={dialog.address}
          onClose={close}
          onSaved={() => {
            notify(dialog.address ? "Đã cập nhật địa chỉ" : "Đã thêm địa chỉ mới");
            close();
          }}
        />
      )}
      {dialog.kind === "delete" && (
        <DeleteAddressDialog
          address={dialog.address}
          note={dialog.address.isDefault ? (addresses.length > 1 ? "Đây là địa chỉ mặc định. Một địa chỉ khác sẽ trở thành mặc định." : "Đây là địa chỉ cuối cùng của bạn. Bạn có thể thêm địa chỉ mới bất cứ lúc nào.") : undefined}
          onClose={close}
          onDeleted={() => notify("Đã xóa địa chỉ")}
        />
      )}
      <Toast toast={toast} onClose={closeToast} />
    </section>
  );
}
