"use client";

import { useRouter } from "next/navigation";
import { useCallback, useRef, useState, type FormEvent } from "react";
import { Toast, type ToastData } from "@/components/Toast";
import { isCommerceError, updateProfile } from "@/lib/api";
import { normalizeName, normalizePhone, validateProfileInput, vietnamDate, type FieldErrors } from "@/lib/api/accountRules";
import { now } from "@/lib/api/runtime";
import type { Gender, User } from "@/lib/models/identity";
import { FormAlert, SelectField, TextField, focusFirstError, primaryButton, secondaryButton } from "./FormField";
import { GENDER_LABEL } from "./profileLabels";
import { UnsavedChangesDialog } from "./UnsavedChangesDialog";
import { useSession } from "./useSession";
import { useUnsavedChanges } from "./useUnsavedChanges";

const ORDER = ["name", "phone", "gender", "birthDate"] as const;
type Field = (typeof ORDER)[number];
interface Values {
  name: string;
  phone: string;
  gender: string;
  birthDate: string;
}

const toValues = (user: User): Values => ({ name: user.name, phone: user.phone, gender: user.gender ?? "", birthDate: user.birthDate ?? "" });
const normalized = (v: Values): Values => ({ ...v, name: normalizeName(v.name), phone: normalizePhone(v.phone) });

/** Cập nhật hồ sơ. Email is shown but read-only. Typed changes are guarded; saving shows a toast and stays here. */
export function ProfileEditForm() {
  const { user } = useSession();
  return user ? <Form key={user.id} user={user} /> : null;
}

function Form({ user }: { user: User }) {
  const router = useRouter();
  const [saved, setSaved] = useState<Values>(() => toValues(user));
  const [values, setValues] = useState<Values>(saved);
  const [touched, setTouched] = useState<Partial<Record<Field, boolean>>>({});
  const [submitted, setSubmitted] = useState(false);
  const [server, setServer] = useState<FieldErrors>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [toast, setToast] = useState<ToastData | null>(null);
  const form = useRef<HTMLFormElement>(null);
  const alert = useRef<HTMLDivElement>(null);
  const toastSeq = useRef(0);
  const today = vietnamDate(now());

  const dirty = JSON.stringify(normalized(values)) !== JSON.stringify(saved);
  const unsaved = useUnsavedChanges(dirty, useCallback((href: string) => router.push(href), [router]));
  const closeToast = useCallback(() => setToast(null), []);

  const found = validateProfileInput({ name: values.name, phone: values.phone, gender: (values.gender || undefined) as Gender | undefined, birthDate: values.birthDate }, today);
  const errorOf = (f: Field): string | undefined => server[f] ?? (submitted || touched[f] ? found[f] : undefined);

  function set(key: Field, value: string) {
    setValues((v) => ({ ...v, [key]: value }));
    if (server[key]) setServer((s) => ({ ...s, [key]: undefined }));
  }
  const blur = (f: Field) => () => setTouched((t) => ({ ...t, [f]: true }));

  async function submit(event: FormEvent) {
    event.preventDefault();
    setFailure(null);
    setSubmitted(true);
    if (Object.keys(found).length > 0) {
      focusFirstError(form.current, ORDER, found, "profile");
      return;
    }
    setBusy(true);
    try {
      const updated = await updateProfile({ name: values.name, phone: values.phone, gender: (values.gender || undefined) as Gender | undefined, birthDate: values.birthDate || undefined });
      const next = toValues(updated);
      setSaved(next);
      setValues(next);
      setSubmitted(false);
      setTouched({});
      setToast({ id: ++toastSeq.current, title: "Đã lưu thay đổi", detail: "Hồ sơ của bạn đã được cập nhật.", action: { label: "Xem thông tin cá nhân", href: "/tai-khoan" } });
    } catch (e) {
      const fields = isCommerceError(e) ? (e.details as { fields?: FieldErrors } | undefined)?.fields : undefined;
      if (fields && Object.keys(fields).length > 0) {
        setServer(fields);
        focusFirstError(form.current, ORDER, fields as Record<string, string>, "profile");
      } else {
        setFailure("Không thể lưu hồ sơ lúc này. Vui lòng thử lại sau.");
        queueMicrotask(() => alert.current?.focus());
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <section aria-labelledby="profile-edit-title" className="rounded-slot bg-shell ring-1 ring-line">
      <header className="border-b border-line p-4 md:p-6">
        <h1 id="profile-edit-title" className="font-display text-2xl font-bold tracking-tight">
          Cập nhật hồ sơ
        </h1>
        <p className="mt-0.5 text-sm text-ink-soft">Thay đổi thông tin cá nhân của bạn.</p>
      </header>
      <form ref={form} onSubmit={submit} noValidate className="space-y-4 p-4 md:p-6">
        {failure && <FormAlert alertRef={alert}>{failure}</FormAlert>}
        <div className="grid gap-4 md:grid-cols-2">
          <TextField id="profile-name" label="Họ và tên" value={values.name} onChange={(e) => set("name", e.target.value)} onBlur={blur("name")} error={errorOf("name")} autoComplete="name" />
          <TextField
            id="profile-phone"
            label="Số điện thoại"
            type="tel"
            inputMode="numeric"
            value={values.phone}
            onChange={(e) => set("phone", e.target.value)}
            onBlur={blur("phone")}
            error={errorOf("phone")}
            hint="10 chữ số, bắt đầu bằng 0"
            autoComplete="tel"
          />
        </div>
        <TextField id="profile-email" label="Email" type="email" value={user.email} readOnly hint="Thay đổi email cần được xác minh. Tính năng này sẽ có ở bản sau." autoComplete="email" />
        <div className="grid gap-4 md:grid-cols-2">
          <SelectField id="profile-gender" label="Giới tính" value={values.gender} onChange={(e) => set("gender", e.target.value)} onBlur={blur("gender")} error={errorOf("gender")}>
            <option value="">Không nêu</option>
            {(Object.keys(GENDER_LABEL) as Gender[]).map((g) => (
              <option key={g} value={g}>
                {GENDER_LABEL[g]}
              </option>
            ))}
          </SelectField>
          <TextField id="profile-birthDate" label="Ngày sinh" type="date" min="1900-01-01" max={today} value={values.birthDate} onChange={(e) => set("birthDate", e.target.value)} onBlur={blur("birthDate")} error={errorOf("birthDate")} autoComplete="bday" />
        </div>
        <div className="flex flex-col-reverse gap-3 border-t border-line pt-4 md:flex-row md:justify-end">
          <button type="button" onClick={() => unsaved.guard("/tai-khoan")} className={secondaryButton}>
            Hủy
          </button>
          <button type="submit" disabled={busy} className={primaryButton}>
            {busy ? "Đang lưu…" : "Lưu thay đổi"}
          </button>
        </div>
      </form>
      <UnsavedChangesDialog open={unsaved.pending !== null} onStay={unsaved.stay} onLeave={unsaved.leave} />
      <Toast toast={toast} onClose={closeToast} />
    </section>
  );
}
