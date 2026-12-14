"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { isCommerceError, signUp } from "@/lib/api";
import { validateSignUpForm, type AccountField, type FieldErrors } from "@/lib/api/accountRules";
import { AuthShell } from "./AuthShell";
import { FormAlert, PasswordField, TextField, focusFirstError, primaryButton } from "./FormField";
import { PasswordStrengthHint } from "./PasswordStrength";
import { safeNextPath, signInLink } from "./safeNext";
import { useSession } from "./useSession";

const ORDER = ["name", "email", "phone", "password", "confirmPassword", "terms"] as const;
type Field = (typeof ORDER)[number];

/** Đăng ký: validates per field on blur and again on submit; a taken email or phone becomes a field error. */
export function SignUpForm({ next }: { next?: string }) {
  const router = useRouter();
  const { user } = useSession();
  const target = safeNextPath(next, "/tai-khoan");
  const [values, setValues] = useState({ name: "", email: "", phone: "", password: "", confirmPassword: "", terms: false });
  const [touched, setTouched] = useState<Partial<Record<Field, boolean>>>({});
  const [submitted, setSubmitted] = useState(false);
  const [server, setServer] = useState<FieldErrors>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const form = useRef<HTMLFormElement>(null);
  const alert = useRef<HTMLDivElement>(null);
  // Set while this form signs in, so the redirect below does not fire a second time for the same session.
  const submitting = useRef(false);

  useEffect(() => {
    if (user && !submitting.current) router.replace(target);
  }, [user, target, router]);
  useEffect(() => {
    if (failure) alert.current?.focus();
  }, [failure]);

  const found = validateSignUpForm(values);
  const errorOf = (f: Field): string | undefined => server[f as AccountField] ?? (submitted || touched[f] ? found[f] : undefined);
  const errors = Object.fromEntries(ORDER.map((f) => [f, errorOf(f)])) as Record<Field, string | undefined>;

  function set<K extends Field>(key: K, value: (typeof values)[K]) {
    setValues((v) => ({ ...v, [key]: value }));
    if (server[key as AccountField]) setServer((s) => ({ ...s, [key]: undefined }));
  }
  const blur = (f: Field) => () => setTouched((t) => ({ ...t, [f]: true }));

  async function submit(event: FormEvent) {
    event.preventDefault();
    setFailure(null);
    setSubmitted(true);
    if (Object.keys(found).length > 0) {
      focusFirstError(form.current, ORDER, found, "signup");
      return;
    }
    setBusy(true);
    submitting.current = true;
    try {
      await signUp({ name: values.name, email: values.email, phone: values.phone, password: values.password });
      setLeaving(true);
      router.replace(target);
    } catch (e) {
      submitting.current = false;
      setBusy(false);
      const fields = isCommerceError(e) ? (e.details as { fields?: FieldErrors } | undefined)?.fields : undefined;
      if (fields && Object.keys(fields).length > 0) {
        setServer(fields);
        focusFirstError(form.current, ORDER, fields as Record<string, string>, "signup");
      } else {
        setFailure("Không thể tạo tài khoản lúc này. Vui lòng thử lại sau.");
      }
    }
  }

  const termsDescribed = errors.terms ? "signup-terms-error" : undefined;

  return (
    <AuthShell crumb="Đăng ký" title="Tạo tài khoản" intro="Mất chưa đến một phút. Chúng tôi không gửi email xác minh ở bước này." panelTitle="Mua sắm gọn hơn với một tài khoản">
      {user || leaving ? (
        <p role="status" className="rounded-tile bg-lagoon-soft px-4 py-3 text-sm font-medium text-lagoon-deep">
          Đang chuyển bạn đến trang tiếp theo…
        </p>
      ) : (
        <form ref={form} onSubmit={submit} noValidate className="space-y-4">
          {failure && <FormAlert alertRef={alert}>{failure}</FormAlert>}
          <TextField id="signup-name" label="Họ và tên" value={values.name} onChange={(e) => set("name", e.target.value)} onBlur={blur("name")} error={errors.name} autoComplete="name" />
          <TextField
            id="signup-email"
            label="Email"
            type="email"
            value={values.email}
            onChange={(e) => set("email", e.target.value)}
            onBlur={blur("email")}
            error={errors.email}
            autoComplete="email"
            autoCapitalize="none"
            spellCheck={false}
          />
          <TextField
            id="signup-phone"
            label="Số điện thoại"
            type="tel"
            inputMode="numeric"
            value={values.phone}
            onChange={(e) => set("phone", e.target.value)}
            onBlur={blur("phone")}
            error={errors.phone}
            hint="10 chữ số, bắt đầu bằng 0"
            autoComplete="tel"
          />
          <PasswordField
            id="signup-password"
            label="Mật khẩu"
            value={values.password}
            onChange={(e) => set("password", e.target.value)}
            onBlur={blur("password")}
            error={errors.password}
            hint="Ít nhất 8 ký tự, gồm chữ cái và chữ số"
            autoComplete="new-password"
            extra={<PasswordStrengthHint password={values.password} />}
          />
          <PasswordField
            id="signup-confirmPassword"
            label="Nhập lại mật khẩu"
            value={values.confirmPassword}
            onChange={(e) => set("confirmPassword", e.target.value)}
            onBlur={blur("confirmPassword")}
            error={errors.confirmPassword}
            autoComplete="new-password"
          />
          <div>
            <label className="flex items-start gap-3 text-sm leading-6">
              <input
                id="signup-terms"
                type="checkbox"
                checked={values.terms}
                onChange={(e) => set("terms", e.target.checked)}
                onBlur={blur("terms")}
                aria-invalid={errors.terms ? true : undefined}
                aria-describedby={termsDescribed}
                className="mt-0.5 size-5 shrink-0 accent-lagoon"
              />
              <span>
                Tôi đồng ý với{" "}
                <Link href="/ho-tro/dieu-khoan-su-dung" target="_blank" rel="noopener" className="font-semibold text-lagoon underline-offset-2 hover:underline">
                  Điều khoản
                </Link>{" "}
                và{" "}
                <Link href="/ho-tro/chinh-sach-bao-mat" target="_blank" rel="noopener" className="font-semibold text-lagoon underline-offset-2 hover:underline">
                  Chính sách bảo mật
                </Link>
              </span>
            </label>
            {errors.terms && (
              <p id="signup-terms-error" className="mt-1 flex gap-1.5 text-xs font-medium text-sale-deep">
                <span aria-hidden="true" className="mt-px grid size-4 shrink-0 place-items-center rounded-full bg-sale font-bold leading-none text-shell">
                  !
                </span>
                <span>{errors.terms}</span>
              </p>
            )}
          </div>
          <button type="submit" disabled={busy} className={`${primaryButton} w-full`}>
            {busy ? "Đang tạo tài khoản…" : "Đăng ký"}
          </button>
          <p className="text-sm text-ink-soft">
            Đã có tài khoản?{" "}
            <Link href={signInLink(next)} className="font-semibold text-lagoon underline-offset-2 hover:underline">
              Đăng nhập
            </Link>
          </p>
        </form>
      )}
    </AuthShell>
  );
}
