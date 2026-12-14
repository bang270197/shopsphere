"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { Logo } from "@/components/Logo";
import { FormAlert, PasswordField, TextField, focusFirstError, primaryButton } from "@/features/identity/FormField";
import { isCommerceError, staffSignIn } from "@/lib/api";
import { peekStaff } from "@/lib/api/staff";
import { ADMIN_SIGN_IN } from "@/lib/labels/admin";
import { ADMIN_HOME, firstAllowedHref, safeAdminNext } from "./adminNav";
import { useStaff } from "./useStaff";

type Errors = { email?: string; password?: string };

/** Staff sign-in at `/admin/dang-nhap`: email and password. A signed-in staff member is sent on instead of seeing the form. */
export function StaffSignInForm({ next, reason }: { next?: string; reason?: string }) {
  const router = useRouter();
  const { access } = useStaff();
  const staff = access.staff;
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [errors, setErrors] = useState<Errors>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const form = useRef<HTMLFormElement>(null);
  const alert = useRef<HTMLDivElement>(null);
  const submitting = useRef(false);
  const safeNext = safeAdminNext(next);
  const notice = reason === "het-han" ? ADMIN_SIGN_IN.expired : reason === "vo-hieu" ? ADMIN_SIGN_IN.disabled : null;

  useEffect(() => {
    if (staff && !submitting.current) router.replace(safeNext ?? firstAllowedHref(staff));
  }, [staff, safeNext, router]);

  useEffect(() => {
    if (failure) alert.current?.focus();
  }, [failure]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setFailure(null);
    const found: Errors = {};
    if (email.trim() === "") found.email = ADMIN_SIGN_IN.emailRequired;
    if (password === "") found.password = ADMIN_SIGN_IN.passwordRequired;
    setErrors(found);
    if (found.email || found.password) {
      focusFirstError(form.current, ["email", "password"], found, "staff-signin");
      return;
    }
    setBusy(true);
    submitting.current = true;
    try {
      await staffSignIn({ email, password });
      setLeaving(true);
      // Without a `next`, land on the first section this account may open (a Staff account may lack the dashboard).
      const signedIn = peekStaff();
      router.replace(safeNext ?? (signedIn ? firstAllowedHref(signedIn) : ADMIN_HOME));
    } catch (e) {
      submitting.current = false;
      setBusy(false);
      setPassword("");
      setFailure(isCommerceError(e, "INVALID_CREDENTIALS") || isCommerceError(e, "ACCOUNT_DISABLED") ? e.message : ADMIN_SIGN_IN.failure);
    }
  }

  return (
    <div className="grid min-h-dvh place-items-center px-4 py-10">
      <div className="w-full max-w-md">
        <Link href="/" aria-label="ShopSphere, về cửa hàng" className="mb-6 inline-block">
          <Logo />
        </Link>
        <div className="rounded-slot bg-shell p-6 ring-1 ring-line md:p-8">
          <h1 className="font-display text-2xl font-bold tracking-tight">{ADMIN_SIGN_IN.title}</h1>
          <p className="mt-1.5 text-sm text-ink-soft">{ADMIN_SIGN_IN.intro}</p>
          <div className="mt-6">
            {staff || leaving ? (
              <p role="status" className="rounded-tile bg-lagoon-soft px-4 py-3 text-sm font-medium text-lagoon-deep">
                {ADMIN_SIGN_IN.moving}
              </p>
            ) : (
              <form ref={form} onSubmit={submit} noValidate className="space-y-4">
                {notice && !failure && (
                  <p role="status" className="rounded-tile bg-amber-soft px-3.5 py-2.5 text-sm font-medium text-amber-deep">
                    {notice}
                  </p>
                )}
                {failure && <FormAlert alertRef={alert}>{failure}</FormAlert>}
                <TextField
                  id="staff-signin-email"
                  type="email"
                  label={ADMIN_SIGN_IN.email}
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  error={errors.email}
                  autoComplete="username"
                  autoCapitalize="none"
                  spellCheck={false}
                />
                <PasswordField id="staff-signin-password" label={ADMIN_SIGN_IN.password} value={password} onChange={(e) => setPassword(e.target.value)} error={errors.password} autoComplete="current-password" />
                <button type="submit" disabled={busy} className={`${primaryButton} w-full md:w-full`}>
                  {busy ? ADMIN_SIGN_IN.busy : ADMIN_SIGN_IN.submit}
                </button>
              </form>
            )}
          </div>
        </div>
        <p className="mt-4 text-sm text-ink-soft">
          {ADMIN_SIGN_IN.customerHint}{" "}
          <Link href="/" className="font-semibold text-lagoon underline-offset-2 hover:underline">
            {ADMIN_SIGN_IN.customerLink}
          </Link>
        </p>
      </div>
    </div>
  );
}
