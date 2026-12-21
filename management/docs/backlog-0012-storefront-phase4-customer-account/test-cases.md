# Test cases — Storefront phase 4: customer account

**Ticket:** [backlog/0012-storefront-phase4-customer-account.md](../../backlog/0012-storefront-phase4-customer-account.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
`/dang-nhap`, `/dang-ky`, `/tai-khoan`, `/tai-khoan/cap-nhat`, `/tai-khoan/dia-chi`, header/drawer account menu, route guards, session. Surface `app`, browser (Playwright), dev server, desktop 1366 and mobile 390.

## Use cases (IDs the use-case doc must follow)
- UC-1 Sign in (email or phone) · UC-2 Sign up · UC-3 View personal information · UC-4 Edit profile · UC-5 Manage delivery addresses · UC-6 Route guards and `next` redirect · UC-7 Sign out and session expiry

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 | Signed out | 1. Open `/dang-nhap` 2. Sign in with `minhanh@example.vn` / `matkhau123` | Lands on `/tai-khoan`; header shows the user's name |
| TC-02 | P0 | UC-1 | Signed out | 1. Sign in with phone `0901234567` / `matkhau123` | Signed in |
| TC-03 | P0 | UC-1 | Signed out | 1. Wrong password 2. Unknown email with a valid-looking password | Both show the same generic error "Email/số điện thoại hoặc mật khẩu không đúng"; never says which part is wrong |
| TC-04 | P1 | UC-1 | Signed out | 1. Submit empty form | Per-field Vietnamese errors, tied to fields (`aria-describedby`); focus on the first error |
| TC-05 | P0 | UC-2 | Signed out | 1. Open `/dang-ky` 2. Fill valid new data (name, new email, phone `0xxxxxxxxx`, password `abc12345` twice, tick terms) 3. Submit | Account created, signed in, lands on `/tai-khoan` (or `next`) |
| TC-06 | P0 | UC-2 | Signed out | 1. Use the demo email, then the demo phone | Field error "Email này đã được đăng ký. Hãy đăng nhập hoặc dùng email khác." / "Số điện thoại này đã được đăng ký…"; no account created |
| TC-07 | P1 | UC-2 | Signed out | 1. Try phone `912345678`, `091234567`; password `abcdefgh`, `12345678`, `ab1`; mismatched confirmation; terms unticked | Each rejected with a specific inline Vietnamese error; strength hint reacts to password |
| TC-08 | P0 | UC-2 | After TC-05 | 1. Inspect `localStorage` `shopsphere.mock-db` | No plaintext password anywhere; only salt and hash |
| TC-09 | P0 | UC-3 | Signed in as demo | 1. Open `/tai-khoan` | Shows name, email, phone, gender, birth date, member-since date; avatar = initials; left menu (desktop: "Thông tin cá nhân", "Cập nhật hồ sơ", "Địa chỉ giao hàng", "Đơn hàng của tôi", "Đăng xuất") / tabs (mobile, short labels Thông tin / Cập nhật / Địa chỉ / Đơn hàng) and no dead links |
| TC-10 | P0 | UC-4 | Signed in | 1. `/tai-khoan/cap-nhat` 2. Change name, phone, gender, birth date 3. "Lưu thay đổi" | Success toast; `/tai-khoan` shows new data; header name updated |
| TC-11 | P1 | UC-4 | Signed in | 1. Email field | Read-only with a note that changing it needs verification |
| TC-12 | P1 | UC-4 | Signed in | 1. Edit a field 2. Click a link away (and try to close/reload) | Unsaved-changes warning; "Hủy" returns without saving |
| TC-13 | P0 | UC-5 | Signed in | 1. `/tai-khoan/dia-chi` 2. Add, edit, set default, delete addresses | All work; phone and province → district → ward validation as at checkout; exactly one default |
| TC-14 | P1 | UC-5 | Signed in | 1. Delete the default address 2. Delete the last address | Another is promoted; last address deletable; empty state shown |
| TC-15 | P1 | UC-5 | Added an address on this page | 1. Open `/thanh-toan` | The same address appears at checkout (shared address book) |
| TC-16 | P0 | UC-6 | Signed out | 1. Open `/tai-khoan`, `/tai-khoan/dia-chi`, `/don-hang`, `/thanh-toan` | Each redirects to `/dang-nhap?next=<path>`; after sign-in returns to that path |
| TC-17 | P0 | UC-6 | Signed out | 1. Open `/dang-nhap?next=https://evil.example` and `?next=//evil.example` 2. Sign in | Lands on `/tai-khoan` (external `next` ignored); only same-site relative paths are honoured |
| TC-18 | P1 | UC-6 | Signed in | 1. Open `/dang-nhap` and `/dang-ky` | Redirected to `/tai-khoan` |
| TC-19 | P0 | UC-7 | Signed in with items in cart | 1. "Đăng xuất" | Session cleared, header shows "Đăng nhập / Đăng ký", cart kept |
| TC-20 | P1 | UC-7 | Signed in | 1. In `shopsphere.mock-db` set the session `expiresAt` to a past time 2. Reload an account page | Redirected to sign-in with `next` of the page |
| TC-21 | P1 | UC-1..5 | Any account screen | 1. Check header menu and drawer when signed in / out | Header (desktop) signed in: name and menu (Tài khoản, Đơn hàng của tôi, Địa chỉ, Đăng xuất); signed out: "Đăng nhập / Đăng ký". Mobile drawer: only links "Đơn hàng của tôi" and "Tài khoản của tôi" (or "Đăng nhập / Đăng ký"), no name and no "Đăng xuất" (sign out via the account page) |
| TC-22 | P2 | UC-1..5 | 390px and 1366px | 1. View all five screens, including errors | No overflow; readable; visible focus; errors not colour-only |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Demo user (demo-only): `minhanh@example.vn` or `0901234567` / `matkhau123`. New sign-ups use fresh addresses like `qa+<n>@example.vn`. Fresh browser context per scenario.

## Out of scope
Forgot/reset/change password, OTP, social login, avatar upload, account deletion (not built); plain-http LAN use of `crypto.subtle`.
