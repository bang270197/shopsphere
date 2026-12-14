"use client";

import { useRef, useState, type FormEvent } from "react";
import { Dialog } from "@/components/Dialog";
import { isCommerceError, createAddress, updateAddress } from "@/lib/api";
import { validateAddressInput, type AddressField } from "@/lib/api/addressValidation";
import { GEO, findDistrict, findProvince } from "@/lib/mock/geo";
import { ADDRESS_LABELS, type Address, type AddressInput } from "@/lib/models/identity";

type Errors = Partial<Record<AddressField, string>>;

const input = "mt-1 block min-h-11 w-full rounded-tile border-2 border-line bg-shell px-3 text-base focus:border-lagoon aria-[invalid=true]:border-sale";

function toValues(address?: Address): AddressInput {
  return address
    ? { recipient: address.recipient, phone: address.phone, provinceCode: address.provinceCode, districtCode: address.districtCode, wardCode: address.wardCode, street: address.street, label: address.label, isDefault: address.isDefault }
    : { recipient: "", phone: "", provinceCode: "", districtCode: "", wardCode: "", street: "", label: "Nhà riêng", isDefault: false };
}

const ORDER: AddressField[] = ["recipient", "phone", "provinceCode", "districtCode", "wardCode", "street", "label"];

function Field({ name, label, error, hint, children }: { name: AddressField; label: string; error?: string; hint?: string; children: React.ReactNode }) {
  return (
    <div>
      <label htmlFor={`addr-${name}`} className="text-sm font-semibold">
        {label}
      </label>
      {children}
      {hint && !error && <p id={`addr-${name}-hint`} className="mt-1 text-xs text-ink-soft">{hint}</p>}
      {error && (
        <p id={`addr-${name}-error`} className="mt-1 text-xs font-medium text-sale-deep">
          {error}
        </p>
      )}
    </div>
  );
}

interface AddressDialogProps {
  /** Present when editing. */
  address?: Address;
  onClose: () => void;
  onSaved: (address: Address) => void;
}

/** Add or edit one address. Validates on submit (same rules as the adapter) and focuses the first invalid field. */
export function AddressDialog({ address, onClose, onSaved }: AddressDialogProps) {
  const [values, setValues] = useState<AddressInput>(() => toValues(address));
  const [errors, setErrors] = useState<Errors>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const form = useRef<HTMLFormElement>(null);
  const alreadyDefault = address?.isDefault === true;

  const districts = findProvince(values.provinceCode)?.districts ?? [];
  const wards = findDistrict(values.provinceCode, values.districtCode)?.wards ?? [];

  function set<K extends keyof AddressInput>(key: K, value: AddressInput[K]) {
    setValues((v) => ({ ...v, [key]: value }));
    if (key in errors) setErrors((e) => ({ ...e, [key]: undefined }));
  }

  function focusFirst(found: Errors) {
    const first = ORDER.find((f) => found[f]);
    if (first) form.current?.querySelector<HTMLElement>(`#addr-${first}`)?.focus();
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    setFormError(null);
    const found = validateAddressInput(values);
    if (Object.keys(found).length > 0) {
      setErrors(found);
      focusFirst(found);
      return;
    }
    setBusy(true);
    try {
      const saved = address ? await updateAddress(address.id, values) : await createAddress(values);
      onSaved(saved);
    } catch (e) {
      setBusy(false);
      if (isCommerceError(e, "VALIDATION_FAILED")) {
        const fields = ((e.details as { fields?: Errors } | undefined)?.fields ?? {}) as Errors;
        setErrors(fields);
        focusFirst(fields);
      } else {
        setFormError("Không thể lưu địa chỉ lúc này. Vui lòng thử lại.");
      }
    }
  }

  const errorCount = Object.values(errors).filter(Boolean).length;
  const aria = (name: AddressField) => ({
    "aria-invalid": errors[name] ? (true as const) : undefined,
    "aria-describedby": errors[name] ? `addr-${name}-error` : name === "phone" ? "addr-phone-hint" : undefined,
  });

  return (
    <Dialog open onClose={onClose} title={address ? "Sửa địa chỉ giao hàng" : "Thêm địa chỉ giao hàng"}>
      <form ref={form} onSubmit={submit} noValidate className="space-y-4">
        {errorCount > 0 && (
          <p role="alert" className="rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep">
            Có {errorCount} thông tin chưa hợp lệ. Vui lòng kiểm tra lại các mục được đánh dấu.
          </p>
        )}
        {formError && (
          <p role="alert" className="rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep">
            {formError}
          </p>
        )}
        <div className="grid gap-4 md:grid-cols-2">
          <Field name="recipient" label="Họ và tên" error={errors.recipient}>
            <input id="addr-recipient" autoComplete="name" value={values.recipient} onChange={(e) => set("recipient", e.target.value)} className={input} {...aria("recipient")} />
          </Field>
          <Field name="phone" label="Số điện thoại" error={errors.phone} hint="10 chữ số, bắt đầu bằng 0">
            <input id="addr-phone" type="tel" inputMode="numeric" autoComplete="tel" maxLength={10} value={values.phone} onChange={(e) => set("phone", e.target.value.replace(/\D/g, ""))} className={input} {...aria("phone")} />
          </Field>
        </div>
        <Field name="provinceCode" label="Tỉnh/Thành phố" error={errors.provinceCode}>
          <select
            id="addr-provinceCode"
            value={values.provinceCode}
            onChange={(e) => setValues((v) => ({ ...v, provinceCode: e.target.value, districtCode: "", wardCode: "" }))}
            className={input}
            {...aria("provinceCode")}
          >
            <option value="">Chọn tỉnh/thành phố</option>
            {GEO.map((p) => (
              <option key={p.code} value={p.code}>
                {p.name}
              </option>
            ))}
          </select>
        </Field>
        <div className="grid gap-4 md:grid-cols-2">
          <Field name="districtCode" label="Quận/Huyện" error={errors.districtCode}>
            <select
              id="addr-districtCode"
              value={values.districtCode}
              disabled={districts.length === 0}
              onChange={(e) => setValues((v) => ({ ...v, districtCode: e.target.value, wardCode: "" }))}
              className={`${input} disabled:bg-mist disabled:text-ink-soft`}
              {...aria("districtCode")}
            >
              <option value="">Chọn quận/huyện</option>
              {districts.map((d) => (
                <option key={d.code} value={d.code}>
                  {d.name}
                </option>
              ))}
            </select>
          </Field>
          <Field name="wardCode" label="Phường/Xã" error={errors.wardCode}>
            <select id="addr-wardCode" value={values.wardCode} disabled={wards.length === 0} onChange={(e) => set("wardCode", e.target.value)} className={`${input} disabled:bg-mist disabled:text-ink-soft`} {...aria("wardCode")}>
              <option value="">Chọn phường/xã</option>
              {wards.map((w) => (
                <option key={w.code} value={w.code}>
                  {w.name}
                </option>
              ))}
            </select>
          </Field>
        </div>
        <Field name="street" label="Địa chỉ cụ thể" error={errors.street}>
          <input id="addr-street" autoComplete="street-address" placeholder="Số nhà, tên đường" value={values.street} onChange={(e) => set("street", e.target.value)} className={input} {...aria("street")} />
        </Field>
        <fieldset>
          <legend className="text-sm font-semibold">Nhãn địa chỉ</legend>
          <div className="mt-1 flex gap-2">
            {ADDRESS_LABELS.map((l) => (
              <label key={l} className={`flex min-h-11 flex-1 cursor-pointer items-center justify-center rounded-tile border-2 px-3 text-sm font-medium has-[:focus-visible]:outline has-[:focus-visible]:outline-[3px] has-[:focus-visible]:outline-lagoon ${values.label === l ? "border-lagoon bg-lagoon-soft text-lagoon-deep" : "border-line hover:border-lagoon"}`}>
                <input type="radio" name="address-label" id={l === ADDRESS_LABELS[0] ? "addr-label" : undefined} value={l} checked={values.label === l} onChange={() => set("label", l)} className="sr-only" />
                {l}
              </label>
            ))}
          </div>
        </fieldset>
        <label className={`flex items-center gap-3 text-sm ${alreadyDefault ? "text-ink-soft" : ""}`}>
          <input type="checkbox" checked={values.isDefault || alreadyDefault} disabled={alreadyDefault} onChange={(e) => set("isDefault", e.target.checked)} className="size-5 accent-lagoon" />
          <span>
            Đặt làm địa chỉ mặc định
            {alreadyDefault && <span className="block text-xs">Đây là địa chỉ mặc định. Chọn địa chỉ khác làm mặc định để thay đổi.</span>}
          </span>
        </label>
        <div className="flex flex-col-reverse gap-3 border-t border-line pt-4 md:flex-row md:justify-end">
          <button type="button" onClick={onClose} className="min-h-11 rounded-tile border-2 border-line px-5 text-sm font-semibold hover:bg-mist">
            Hủy
          </button>
          <button type="submit" disabled={busy} className="min-h-11 rounded-tile bg-lagoon px-6 text-sm font-semibold text-shell hover:bg-lagoon-deep disabled:cursor-wait disabled:opacity-70">
            {busy ? "Đang lưu…" : address ? "Lưu thay đổi" : "Lưu địa chỉ"}
          </button>
        </div>
      </form>
    </Dialog>
  );
}
