# Backlog 0012: Storefront phase 4 — customer account (sign-in, sign-up, profile, addresses)

**Status:** Done (Owner duyệt 2026-12-22) (after 0011; same folder, so sequential)  ·  **Priority:** High  ·  **Surfaces:** app  ·  **Opened:** 2026-12-12  ·  **Doc tier:** Full
**Epic:** ShopSphere Storefront UI (phase 4)

## Context
Owner's requirements for the customer account (2026-12-12). **Read 0010 first:** it already builds the mock session (`getSession`, `signIn`, `signOut`), a seeded demo user, a temporary sign-in on `/dang-nhap`, and the address-book logic and dialog used at checkout. This ticket replaces the temporary sign-in with the real screens and adds the rest. **Reuse the 0010 address functions and form; do not duplicate them.** **Auto-persisted:** No — Owner supplied the requirements.

## Requirements (Owner) — screens
1. Đăng nhập (sign-in).
2. Đăng ký (sign-up).
3. Thông tin cá nhân (personal information).
4. Cập nhật hồ sơ (edit profile).
5. Quản lý địa chỉ giao hàng (manage delivery addresses).

## PM calls (Owner may override)
- **Routes:** `/dang-nhap`, `/dang-ky`, `/tai-khoan` (thông tin cá nhân, read view), `/tai-khoan/cap-nhat` (cập nhật hồ sơ), `/tai-khoan/dia-chi` (quản lý địa chỉ). The account area has a left menu (desktop) / top tabs (mobile) with these three entries plus "Đăng xuất". Order history, wishlist and change-password are **not requested**, so they are not built (the menu leaves no dead links).
- **Sign-in:** identifier = **email or Vietnamese phone number** + password; "Hiện/ẩn mật khẩu"; generic error "Email/số điện thoại hoặc mật khẩu không đúng" (never says which part is wrong); link to sign-up. Success returns to `?next=` **only if it is a same-site relative path** (guard against open redirects), otherwise to `/tai-khoan`.
- **Sign-up fields:** họ và tên, email, số điện thoại (10 digits starting with 0), mật khẩu (≥ 8 characters, at least one letter and one digit, with a simple strength hint), nhập lại mật khẩu, tick "Tôi đồng ý với Điều khoản và Chính sách bảo mật" (links to the existing support pages). Inline per-field validation in Vietnamese, errors tied to fields with `aria-describedby`; duplicate email/phone → field error. Success signs the user in and goes to `?next=` or `/tai-khoan`. No email verification/OTP now (candidate for later).
- **Profile fields:** họ và tên, email (shown, **read-only**, with a note that changing it needs verification, a later feature), số điện thoại, giới tính, ngày sinh; avatar = initials (no upload). View page shows them plus member-since date; edit page has "Lưu thay đổi" / "Hủy", unsaved-changes warning, success toast.
- **Addresses page:** the 0010 address list (default badge, add, edit, delete, set default) as a full page; same validation (phone regex, tỉnh → quận → phường dataset). Deleting the default address promotes another; the last address can be deleted.
- **Guards:** `/tai-khoan/**` and `/thanh-toan` need a session, else `/dang-nhap?next=…`; signed-in users opening sign-in/sign-up are redirected to `/tai-khoan`. Header account entry shows the name and a menu (Tài khoản, Địa chỉ, Đăng xuất) when signed in, "Đăng nhập / Đăng ký" otherwise. Signing out clears the session but **keeps the cart**.
- **Mock security (honest about limits):** the mock adapter must **never store plaintext passwords**: salted SHA-256 via `crypto.subtle` is enough for the mock, documented as mock-only. The real backend will use a slow hash (bcrypt/argon2) and stateless JWT with the `CUSTOMER` / `ADMIN` roles from the backend docs; the session object shape here is the draft contract: `{ userId, name, role, expiresAt }`. The session expires (e.g. 7 days) and the UI handles expiry by redirecting to sign-in with the `next` path.
- **Adapter contract (draft API):** `signUp({ name, email, phone, password })`, `signIn({ identifier, password })`, `signOut()`, `getSession()`, `getProfile()`, `updateProfile({ name, phone, gender?, birthDate? })` plus the 0010 address functions. Errors are typed `{ code, message, details }`: `VALIDATION_FAILED` (with per-field `details`), `EMAIL_TAKEN`, `PHONE_TAKEN`, `INVALID_CREDENTIALS`, `UNAUTHENTICATED`.
- All user-facing text in Vietnamese with diacritics; autocomplete attributes (`email`, `tel`, `current-password`, `new-password`, `name`); keyboard and screen-reader friendly; visible focus; no colour-only error signals.
- Not built now: social login, OTP, email verification, forgot/reset password, change password, avatar upload, account deletion, login attempt limiting. List them in the report as candidates (forgot-password is the one a real shop needs soonest).

## Plan
- app: design plan first (calm, trustworthy forms; extend tokens), then build. Business rules (validation, uniqueness, password hashing, session expiry, `next` sanitising) live as pure tested functions in the adapter layer. Tests: validators (phone, email, password), duplicate detection, sign-in success/failure, no plaintext password in storage, `next` open-redirect cases, guards, profile update, address page behaviours. Seeded demo user still works (document its credentials in the frontend README as demo-only).
- Out of scope: backend calls, admin, orders list.

## Verification
`npm run lint`, `npm test` (counts), `npm run build`; dev smoke of: sign-up → profile view → edit → addresses add/edit/delete/default → sign-out → sign-in (email and phone) → guarded route redirect → sign-in with bad password; screenshots (desktop + ~390–500px) of all five screens including validation errors; PM re-runs lint/test and inspects `localStorage` to confirm no plaintext password.

## Outcome
- Built (`frontend/src`): `lib/api/{identity,accountRules,passwordHash}.ts` (+ `signUp`, `signIn({identifier,password})`, `getProfile`, `updateProfile`, `peekUser`; salted SHA-256 mock hash, session `{userId,name,role,expiresAt}`), `lib/models/identity.ts`, `mockDb` users list; `features/identity/*` (SignInForm, SignUpForm, AuthShell, PasswordStrength, AccountShell, ProfileView, ProfileEditForm, AddressBookPage, HeaderAccount, unsaved-changes guard); routes `/dang-nhap`, `/dang-ky`, `/tai-khoan`, `/tai-khoan/cap-nhat`, `/tai-khoan/dia-chi`; header and drawer account menu; `TempSignIn` removed; checkout address pieces shared via `addressDisplay.tsx`.
- Verified via (agent): tsc 0; lint clean; 582 tests / 42 files; build green (25 pages); browser run 39/39 checks twice, console clean (guards with `next`, open-redirect rejected, sign-in by email and phone, generic wrong-password message, duplicate email/phone errors, no plaintext password in storage, addresses CRUD with default promotion, profile edit with unsaved-changes warning, sign-out keeps cart, session expiry redirect); screenshots 1366/390 (some not viewed: 1366 edit/toast/address dialog, clean sign-in/sign-up at 390).
- Verified via (PM, independent): `npm run lint` exit 0; `npm test` 42 files / 582 passed; `npm run build` exit 0; no dev server left. PM did not view screenshots.
- Contract changes (accepted by PM, draft contract only): `Session {userId,name,role,expiresAt}`; `User` gains `role`, `createdAt`, optional `gender`/`birthDate`, `phone` required; `SignInInput {identifier,password}`; new `signUp`/`getProfile`/`updateProfile`; error codes `EMAIL_TAKEN`, `PHONE_TAKEN`; `MockDb.users`.
- Notes: session expiry uses the real clock (not the simulation offset); sessions stored without `expiresAt` count as signed out (testers sign in once more); `crypto.subtle` needs https/localhost (mock sign-in fails on plain-http LAN addresses — no fallback built); browser Back cannot be intercepted by the App Router (native prompt only on reload/close). Demo credentials (demo-only, in README): `minhanh@example.vn` or `0901234567` / `matkhau123`.
- Not built, candidates: forgot/reset password (first a real shop needs), change password, email verification/OTP, social login, avatar upload, account deletion, login attempt limiting.
- Harness delta: with vitest fake timers use the bare global `setTimeout`; reset module-level flags in `beforeEach`; in Playwright wait on `u.pathname ===`, scope alerts as `form [role=alert]`; `setup({signedIn})` fixture and `testRouter.tsx` are reusable for 0013–0015; key profile-object hooks on a JSON string.
- Docs and QA (2026-12-20): [docs/backlog-0012-storefront-phase4-customer-account](../docs/backlog-0012-storefront-phase4-customer-account/) — test-cases (PM/BA), use-case (+ API design for 0012/0013) (app), qa-report **PASS**.
