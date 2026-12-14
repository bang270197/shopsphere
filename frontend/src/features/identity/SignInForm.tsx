"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { isCommerceError, signIn } from "@/lib/api";
import { FormAlert, PasswordField, TextField, focusFirstError, primaryButton } from "./FormField";
import { AuthShell } from "./AuthShell";
import { safeNextPath, signUpHref } from "./safeNext";
import { useSession } from "./useSession";

type Errors = { identifier?: string; password?: string };

/** Đăng nhập: email or phone number plus password. A signed-in visitor is sent on instead of seeing the form. */
export function SignInForm({ next }: { next?: string }) {
  const router = useRouter();
  const { user } = useSession();
  const target = safeNextPath(next, "/tai-khoan");
  const [identifier, setIdentifier] = useState("");
  const [password, setPassword] = useState("");
  const [errors, setErrors] = useState<Errors>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const form = useRef<HTMLFormElement>(null);
  const alert = useRef<HTMLDivElement>(null);
  // Set while this form signs in, so the redirect below does not fire a second time for the same session.
  const submitting = useRef(false);

  // Opening sign-in while signed in, or signing in here, both end at the destination.
  useEffect(() => {
    if (user && !submitting.current) router.replace(target);
  }, [user, target, router]);

  useEffect(() => {
    if (failure) alert.current?.focus();
  }, [failure]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setFailure(null);
    const found: Errors = {};
    if (identifier.trim() === "") found.identifier = "Nhập email hoặc số điện thoại.";
    if (password === "") found.password = "Nhập mật khẩu.";
    setErrors(found);
    if (found.identifier || found.password) {
      focusFirstError(form.current, ["identifier", "password"], found, "signin");
      return;
    }
    setBusy(true);
    submitting.current = true;
    try {
      await signIn({ identifier, password });
      setLeaving(true);
      router.replace(target);
    } catch (e) {
      submitting.current = false;
      setBusy(false);
      setPassword("");
      setFailure(isCommerceError(e, "INVALID_CREDENTIALS") ? e.message : "Không thể đăng nhập lúc này. Vui lòng thử lại sau.");
    }
  }

  return (
    <AuthShell crumb="Đăng nhập" title="Đăng nhập" intro="Dùng email hoặc số điện thoại đã đăng ký." panelTitle="Chào mừng bạn quay lại ShopSphere">
      {user || leaving ? (
        <p role="status" className="rounded-tile bg-lagoon-soft px-4 py-3 text-sm font-medium text-lagoon-deep">
          Đang chuyển bạn đến trang tiếp theo…
        </p>
      ) : (
        <form ref={form} onSubmit={submit} noValidate className="space-y-4">
          {failure && <FormAlert alertRef={alert}>{failure}</FormAlert>}
          <TextField
            id="signin-identifier"
            label="Email hoặc số điện thoại"
            value={identifier}
            onChange={(e) => setIdentifier(e.target.value)}
            error={errors.identifier}
            autoComplete="username"
            autoCapitalize="none"
            spellCheck={false}
          />
          <PasswordField id="signin-password" label="Mật khẩu" value={password} onChange={(e) => setPassword(e.target.value)} error={errors.password} autoComplete="current-password" />
          <button type="submit" disabled={busy} className={`${primaryButton} w-full`}>
            {busy ? "Đang đăng nhập…" : "Đăng nhập"}
          </button>
          <p className="text-sm text-ink-soft">
            Bạn chưa có tài khoản?{" "}
            <Link href={signUpHref(next)} className="font-semibold text-lagoon underline-offset-2 hover:underline">
              Đăng ký
            </Link>
          </p>
        </form>
      )}
    </AuthShell>
  );
}
