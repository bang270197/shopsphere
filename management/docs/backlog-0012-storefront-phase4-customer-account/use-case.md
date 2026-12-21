# Use cases — Storefront phase 4: customer account

**Ticket:** [backlog/0012-storefront-phase4-customer-account.md](../../backlog/0012-storefront-phase4-customer-account.md) · **Surfaces:** app · **Tier:** Full · **Date:** 2026-12-20

## Summary
A customer can register, sign in with an email or a Vietnamese phone number, see and edit their profile, and manage the delivery-address book on dedicated pages. Account pages, checkout and the order screens are guarded by the session; signing out keeps the cart. Everything runs against the mock adapter (`frontend/src/lib/api/identity.ts`); the contract it exposes is a draft for the real backend ([api-design-app.md](api-design-app.md)).

## Actors
- **Visitor** — not signed in; may browse, fill the cart, sign in or sign up.
- **Customer** — signed in with role `CUSTOMER`; owns a profile, an address book and orders.
- **Mock adapter** — stands in for the backend (stores the account, hashes the password, issues the session).

## Use cases

Use-case IDs follow [test-cases.md](test-cases.md).

### UC-1 — Sign in (email or phone)
- **Actor:** Visitor · **Preconditions:** no valid session · **Trigger:** opens `/dang-nhap` (optionally `?next=<path>`), or is redirected there by a guard.
- **Main flow:** 1. Types an email or a phone number into "Email hoặc số điện thoại" and a password ("Hiện/ẩn mật khẩu" toggle available). 2. Submits. 3. The adapter reads the identifier as an email when it contains `@`, otherwise as a phone (`+84…`/`84…` become `0…`), hashes the password with the account's salt and compares. 4. A session is issued and the browser goes to `next` when it is a safe same-site path, else `/tai-khoan`.
- **Alternative / error flows:** empty field → inline error ("Nhập email hoặc số điện thoại." / "Nhập mật khẩu."), focus on the first error, no call made · wrong password **or** unknown account → the same alert "Email/số điện thoại hoặc mật khẩu không đúng." (the unknown-account path hashes against a dummy salt so it takes the same time), password field cleared · other failure → "Không thể đăng nhập lúc này. Vui lòng thử lại sau." · already signed in → the form is replaced by "Đang chuyển bạn đến trang tiếp theo…" and the browser is redirected to the target.
- **Postconditions:** a session `{ userId, name, role, expiresAt }` is stored; the header shows the customer's name.
- **Business rules:** the failure never says which part was wrong; the form links to "Đăng ký" and keeps `next`.

```mermaid
flowchart TD
  A[Open /dang-nhap?next=…] --> S{Already signed in?}
  S -- yes --> R[Redirect to safe next or /tai-khoan]
  S -- no --> B[Enter identifier + password]
  B --> C{Both fields filled?}
  C -- no --> E1[Inline field errors, focus first] --> B
  C -- yes --> D{Account found and hash matches?}
  D -- no --> E2["Generic alert: Email/số điện thoại hoặc mật khẩu không đúng"] --> B
  D -- yes --> F[Session issued, expires in 7 days] --> R
```

### UC-2 — Sign up
- **Actor:** Visitor · **Preconditions:** no session · **Trigger:** opens `/dang-ky` (optionally `?next=`).
- **Main flow:** 1. Fills họ và tên, email, số điện thoại, mật khẩu (with a strength hint), nhập lại mật khẩu, and ticks "Tôi đồng ý với Điều khoản và Chính sách bảo mật" (links open `/ho-tro/dieu-khoan-su-dung` and `/ho-tro/chinh-sach-bao-mat` in a new tab). 2. Fields validate on blur and again on submit. 3. The adapter validates, makes a random salt, stores `salt + SHA-256(salt:password)` and the new user with role `CUSTOMER`, creates an empty address book and signs the user in. 4. Redirect to a safe `next` or `/tai-khoan`.
- **Alternative / error flows:** invalid field → specific Vietnamese message tied to the field with `aria-describedby`, focus on the first error · email or phone already used → field error on that field ("Email này đã được đăng ký…" / "Số điện thoại này đã được đăng ký…"), no account created · unexpected failure → alert "Không thể tạo tài khoản lúc này. Vui lòng thử lại sau."
- **Postconditions:** a new account and a session exist; no email verification or OTP.
- **Business rules:** name 2–60 letters/space/`.'-`; email format and ≤ 254 chars (stored lower-case); phone 10 digits starting with 0; password 8–64 characters with at least one letter and one digit (never trimmed); confirmation must match; terms must be ticked. Strength hint: weak / medium / strong (hint only).

```mermaid
flowchart TD
  A[Open /dang-ky] --> B[Fill form]
  B --> C{Client rules pass?}
  C -- no --> E1[Inline errors, focus first] --> B
  C -- yes --> D[signUp]
  D --> V{Adapter rules pass?}
  V -- no --> E1
  V -- yes --> T{Email or phone taken?}
  T -- yes --> E2[Field error on email/phone] --> B
  T -- no --> H[Hash password with fresh salt, store user] --> S[Session issued] --> R[Redirect to safe next or /tai-khoan]
```

### UC-3 — View personal information
- **Actor:** Customer · **Preconditions:** session · **Trigger:** opens `/tai-khoan`.
- **Main flow:** 1. The account frame shows the avatar (initials), name and email, and a menu: "Thông tin cá nhân", "Cập nhật hồ sơ", "Địa chỉ giao hàng", "Đơn hàng của tôi" and "Đăng xuất" (desktop: left menu; mobile: a four-tab row with short labels Thông tin / Cập nhật / Địa chỉ / Đơn hàng plus a separate "Đăng xuất" button beside the avatar). 2. The page lists họ và tên, email, số điện thoại, giới tính, ngày sinh ("Chưa cập nhật" when empty) and "Thành viên từ dd/MM/yyyy".
- **Alternative flows:** while the session is loading a skeleton is shown; no session → UC-6.
- **Postconditions:** none (read only). "Cập nhật hồ sơ" button leads to UC-4.

### UC-4 — Edit profile
- **Actor:** Customer · **Preconditions:** session · **Trigger:** opens `/tai-khoan/cap-nhat`.
- **Main flow:** 1. Edits name, phone, gender (Không nêu / Nam / Nữ / Khác), birth date. Email is shown read-only with the note "Thay đổi email cần được xác minh. Tính năng này sẽ có ở bản sau." 2. "Lưu thay đổi". 3. The adapter validates, rejects a phone used by another account, saves and returns the profile. 4. Toast "Đã lưu thay đổi" with a link "Xem thông tin cá nhân"; the form stays open on the saved values and the header name updates.
- **Alternative / error flows:** invalid field → inline error · phone belongs to another account → field error · unexpected → alert "Không thể lưu hồ sơ lúc này…" · edited but unsaved and the customer clicks any in-app link or "Hủy" → dialog "Thay đổi chưa được lưu" (Rời đi, không lưu / Ở lại chỉnh sửa); reload/close shows the browser's native prompt · "Hủy" with nothing changed → back to `/tai-khoan` without saving.
- **Business rules:** birth date must be a real past date not before 1900; emptying gender/birth date clears them; email cannot be changed.

```mermaid
flowchart TD
  A[/tai-khoan/cap-nhat/] --> B[Edit fields]
  B --> C{Submit}
  C --> D{Valid and phone free?}
  D -- no --> E[Field error] --> B
  D -- yes --> F[Saved: toast + header name updated]
  B --> G{Leave with unsaved changes?}
  G -- yes --> H[Dialog: stay or leave without saving]
  G -- no --> I[Navigate]
```

### UC-5 — Manage delivery addresses
- **Actor:** Customer · **Preconditions:** session · **Trigger:** opens `/tai-khoan/dia-chi`.
- **Main flow:** 1. Sees the address cards (default first, "mặc định" badge). 2. "Thêm địa chỉ mới" or "Sửa" opens the same address dialog used at checkout (recipient, phone, tỉnh → quận → phường, street, label, default); "Đặt làm mặc định" promotes a card; "Xóa" asks for confirmation. 3. Toasts: "Đã thêm địa chỉ mới", "Đã cập nhật địa chỉ", "Đã đặt làm địa chỉ mặc định", "Đã xóa địa chỉ".
- **Alternative / error flows:** the first address becomes the default automatically · deleting the default promotes the oldest remaining address (the dialog says so) · the last address can be deleted and the empty state "Bạn chưa có địa chỉ giao hàng nào" appears · validation failure → field errors in the dialog · unknown address id → `INVALID_ADDRESS`.
- **Postconditions:** exactly one default address whenever the book is not empty; the same book feeds `/thanh-toan` (shared adapter functions, not duplicated).

```mermaid
flowchart TD
  A[/tai-khoan/dia-chi/] --> B{Action}
  B -- add or edit --> C[Address dialog] --> D{Valid?}
  D -- no --> C
  D -- yes --> E[Saved, one default kept]
  B -- set default --> E
  B -- delete --> F[Confirm] --> G{Was default?}
  G -- yes --> H[Oldest remaining becomes default] --> E
  G -- no --> E
```

### UC-6 — Route guards and `next` redirect
- **Actor:** Visitor / Customer · **Trigger:** opens a guarded or auth route.
- **Main flow:** `/tai-khoan/**` (via `AccountShell`), `/don-hang`, `/don-hang/[ma]`, `/don-hang/[ma]/theo-doi` and `/thanh-toan` without a valid session redirect to `/dang-nhap?next=<encoded path>`. After sign-in or sign-up the browser returns to that path.
- **Alternative flows:** `next` is honoured only when it starts with `/`, not `//`, has no backslash or control characters and does not point back to `/dang-nhap` or `/dang-ky`; anything else (`https://evil.example`, `//evil.example`) falls back to `/tai-khoan` · a signed-in customer opening `/dang-nhap` or `/dang-ky` is redirected to the target at once · the route being left by "Đăng xuất" is not bounced to sign-in.
- **Business rules:** the open-redirect guard is the pure function `safeNextPath`.

```mermaid
flowchart TD
  A[Open guarded route] --> B{Valid session?}
  B -- yes --> C[Show page]
  B -- no --> D["Redirect /dang-nhap?next=path"]
  D --> E[Sign in or sign up] --> F{next safe?}
  F -- yes --> G[Go to next]
  F -- no --> H[Go to /tai-khoan]
```

### UC-7 — Sign out and session expiry
- **Actor:** Customer · **Preconditions:** session · **Trigger:** "Đăng xuất" (account menu, mobile button, header menu) or the session reaching `expiresAt`.
- **Main flow (sign out):** `signOut` clears the session only; the cart is untouched; the browser goes to `/`; the header shows "Đăng nhập / Đăng ký".
- **Alternative flows (expiry):** a session lasts 7 days; the session hook re-checks at the expiry instant, on tab focus and on visibility change, so an expired session reads as signed out without a reload and the guards redirect to `/dang-nhap?next=<current path>` · a stored session without `expiresAt` counts as signed out.
- **Postconditions:** no session; cart items still present.

```mermaid
stateDiagram-v2
  [*] --> SignedOut
  SignedOut --> SignedIn: signIn / signUp
  SignedIn --> SignedOut: signOut (cart kept)
  SignedIn --> SignedOut: now >= expiresAt (7 days)
```

## Lifecycle
Session: see UC-7 diagram. The account itself has no states (no deactivation or deletion built).

## Non-functional notes
- **Security (mock-only, stated honestly):** passwords are stored only as a random 16-byte salt and a salted SHA-256 digest via `crypto.subtle`; a fast hash is unacceptable for real credentials. The real backend uses bcrypt/argon2 and a stateless JWT with the `CUSTOMER` / `ADMIN` roles. Digest comparison does not exit at the first different character.
- `crypto.subtle` needs https or localhost; sign-in/up on a plain-http LAN address fails (no fallback built).
- Personal data handled: name, email, phone, gender, birth date, addresses, kept in browser storage (`shopsphere.mock-db`).
- Accessibility: Vietnamese text, `autocomplete` attributes (`username`/`email`/`tel`/`name`/`current-password`/`new-password`), errors tied to fields and never colour-only, visible focus.

## Assumptions & open questions
- Assumption: the demo user (`minhanh@example.vn` or `0901234567` / `matkhau123`) stays seeded; demo-only, documented in the frontend README.
- Assumption: session expiry uses the real clock, not the simulation offset.
- Observation: the mobile drawer shows only two plain links ("Đơn hàng của tôi" and "Tài khoản của tôi" / "Đăng nhập / Đăng ký"); the name and "Đăng xuất" live in the header menu and the account page.
- Open: forgot/reset password is the first feature a real shop needs; not built.
- Open: the browser Back button cannot be intercepted by the App Router, so the unsaved-changes warning covers in-app links, "Hủy" and reload/close only.

## Out of scope
Social login, OTP, email verification, forgot/reset/change password, avatar upload, account deletion, login-attempt limiting, wishlist; backend calls.

## Related
- API design (app, draft contract): [api-design-app.md](api-design-app.md) · Test cases: [test-cases.md](test-cases.md) · Ticket: [backlog 0012](../../backlog/0012-storefront-phase4-customer-account.md) · Builds on [0010](../backlog-0010-storefront-phase3b-checkout/use-case.md)
