# Impact assessment — Show/hide password control misaligned; replaced with an eye icon (app)

**Ticket:** [bugs/0003-password-toggle-misaligned-use-eye-icon.md](../../bugs/0003-password-toggle-misaligned-use-eye-icon.md) · **Tier:** Light · **Date:** 2026-12-20
**Severity:** Low · **Fix risk:** Low

## 1. The defect
- **Symptom:** the "Hiện mật khẩu / Ẩn mật khẩu" text button sat off-centre in the password input, and its width varied with the label.
- **Root cause:** `features/identity/FormField.tsx` (`PasswordField`) positioned the button with `absolute right-1 top-2 h-9` inside a `relative` wrapper, but the input inside carried `mt-1` (4px). The wrapper was therefore 4px taller than the visible input box, and a fixed `top-2` offset can't centre against it. The text label also forced `pr-24` padding.
- **Trigger conditions:** every password field (sign-in, sign-up x2, staff sign-in); it was visible at any viewport.
- **Why tests didn't catch it:** tests assert behaviour (type switch), not geometry. **Test added:** `src/features/identity/PasswordField.test.tsx` (type/label/aria-pressed/icon swap, no form submit, toggle sits in the same wrapper as the input and not the error). Geometry was checked in a real browser instead (section 4).

```mermaid
sequenceDiagram
  participant U as User
  participant F as PasswordField
  participant T as PasswordToggle
  U->>F: open form
  Note over F: BEFORE: wrapper = input + mt-1, button top-2 h-9 (off-centre), text label
  Note over F: AFTER: wrapper mt-1 holds only input; toggle inset-y-0 w-11 place-items-center
  U->>T: click eye
  T->>F: setShown(!shown)
  F-->>U: type text, crossed eye, label "Ẩn mật khẩu", aria-pressed=true
```

## 2. Impact of the bug (before the fix)
- **Who/what was affected:** all customers and staff using any password field.
- **Data impact:** none.
- **Duration & scale:** since the field was introduced; cosmetic.
- **Workaround that existed:** the toggle still worked.

## 3. Impact of the fix (what it changes)
- **Files changed:** `src/components/Icons.tsx` (+`EyeIcon`, `EyeOffIcon`), `src/features/identity/PasswordToggle.tsx` (new, shared button), `src/features/identity/FormField.tsx` (`PasswordField` uses it; `mt-1` moved to the wrapper, input `pr-12`), `src/features/identity/PasswordField.test.tsx` (new).
- **Behavior visible to consumers:** text button becomes an icon button, 44x44px hit area, vertically centred on the input; open eye = hidden, crossed eye = shown. Accessible name and `aria-pressed` unchanged ("Hiện mật khẩu" / "Ẩn mật khẩu"), so existing tests and screen readers see the same control.
- **Contract touched?** no. **Other surfaces affected:** none. **Data / migration:** none.
- `PasswordField` is the single password input in the app (`SignInForm`, `SignUpForm` x2, admin `StaffSignInForm`); no other password inputs exist (grepped `type="password"`).

## 4. Regression risk
```mermaid
flowchart LR
  F[PasswordField + PasswordToggle] --> A[SignInForm]
  F --> B[SignUpForm + PasswordStrength]
  F --> C[StaffSignInForm]
```
- **Areas that could break:** layout of `extra` (strength meter) and hint/error placement under the field; both stay outside the relative wrapper.
- **Tests covering them:** `PasswordField.test.tsx` (3), `SignInForm.test.tsx`, `SignUpForm.test.tsx`, `StaffSignInForm.test.tsx`. Full suite 92 files / 1383 tests green.
- **Browser check (Chromium, dev server):** sign-in, sign-up, admin sign-in at 1366px and 390px, clean and with error messages under the field (and shown state): button centre Y equals input centre Y in all 18 measurements, button 44x44, button right edge equals input right edge, no console errors. Screenshots: `docs/bug-0003-password-toggle-misaligned-use-eye-icon/qa-evidence/`.
- **Not covered:** Safari/Firefox; the text field has no right padding when the browser injects its own reveal icon (Edge/IE native password reveal) — not checked.

## 5. Rollout & rollback
- **Deploy notes:** none (frontend only). **Rollback:** revert the four files above.
- **Post-fix checks:** SF-53 in `ui-test-guide.md` (toggle works) on sign-in and sign-up.

## 6. Follow-ups
- Labels "Hiện/Ẩn mật khẩu" are hardcoded Vietnamese in `PasswordToggle.tsx` as before (no i18n layer exists in this surface).
- Edge's native password-reveal icon could double up with ours; consider `::-ms-reveal { display: none }` if reported.
