# Bug 0003: Show/hide password control is misaligned — replace with an eye icon

**Status:** Done (Owner duyệt 2026-12-22)
**Priority:** Low
**Surfaces:** app
**Doc tier:** Light
**Opened:** 2026-12-20
**Reported by:** Owner

## Context
Owner report: the "show / hide password" control on password fields is visually misaligned, and the Owner wants it to be an **eye icon** (open eye = password hidden, click to show; crossed-out eye = password visible, click to hide) instead of the current control. Password fields live in `features/identity/FormField.tsx` (used by `SignInForm`, `SignUpForm`) and likely `features/admin/StaffSignInForm.tsx`; check every password input, including account/change-password screens if any.
**Auto-persisted:** Yes — 1 surface / correction / no call / internal.

## Plan
- app: one shared password-toggle component (reuse `components/Icons.tsx` style; add eye / eye-off icons there), vertically centred inside the input on the right, with enough input padding so text never runs under it, a hit area ≥ 40px, `aria-label` ("Hiện mật khẩu" / "Ẩn mật khẩu") and `aria-pressed`, keyboard-focusable, no form submit on click. Use it on every password field (storefront and admin). Check desktop and ~390px, with and without an error message under the field.
- Tests: toggling switches `type` between password and text; label changes; icon rendered; not submitting the form.
- Write `docs/bug-0003-password-toggle-misaligned-use-eye-icon/impact-assessment-app.md` and an INDEX row.
- Out of scope: password strength meter, validation rules.

## Outcome
Done (app). Shared `PasswordToggle` (eye / crossed-eye icons added to `components/Icons.tsx`) now used by `PasswordField`, which backs every password input (sign-in, sign-up x2, staff sign-in). Root cause: wrapper included the input's `mt-1` so fixed `top-2` could not centre the button; fixed by moving `mt-1` to the wrapper and centring the toggle with `inset-y-0`. Hit area 44x44, `aria-label`/`aria-pressed`/`aria-controls`, `type="button"`.
Evidence: lint clean; `npm test` 92 files / 1383 tests passed (3 new in `PasswordField.test.tsx`); `npm run build` green. Chromium at 1366px and 390px on 3 forms, clean and with error text: button/input centre Y equal in all cases, no console errors. Screenshots in `docs/bug-0003-password-toggle-misaligned-use-eye-icon/qa-evidence/`. Docs: `impact-assessment-app.md`. QA pending.
