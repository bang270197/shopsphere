# QA report — backlog 0012 storefront phase4 customer account

**Ticket:** [backlog/0012-storefront-phase4-customer-account.md](../../backlog/0012-storefront-phase4-customer-account.md) · **Date:** 2026-12-20
**Verdict:** PASS
**Environment:** local dev server `npm run dev` at http://localhost:3000 (already running, not restarted), mock adapter (`localStorage` `shopsphere.mock-db`); Playwright 1.x with headless Chromium, desktop 1366×900 and mobile 390×844; a fresh browser context per scenario (clean `localStorage`, seed written once). Demo account `minhanh@example.vn` / `matkhau123`; new users `qa+…@example.vn`. Black-box: no product code read or changed. A second QA agent tested bugs 0004/0005/0006 on the same server in other contexts.

**Counts:** 22 passed / 0 failed / 0 blocked (22 BA test cases) · QA-NN extras listed separately.

## Results — BA test cases

| ID | Priority | Status | Evidence | Notes |
|---|---|---|---|---|
| TC-01 | P0 | PASS | `TC-01-desktop.png` | Sign in with email — 2 checks ok |
| TC-02 | P0 | PASS | `TC-02.png` | Sign in with phone — 3 checks ok |
| TC-03 | P0 | PASS | `TC-03-unknown-account.png` `TC-03-wrong-password.png` | Generic error — 4 checks ok |
| TC-04 | P1 | PASS | `TC-04.png` | Empty form — 3 checks ok |
| TC-05 | P0 | PASS | `TC-05-after.png` `TC-05-filled.png` | Sign up — 3 checks ok |
| TC-06 | P0 | PASS | `TC-06-dup-email.png` `TC-06-dup-phone.png` | Duplicates — 4 checks ok |
| TC-07 | P1 | PASS | `TC-07-strength.png` `TC-07-terms.png` | Validation — 8 checks ok |
| TC-08 | P0 | PASS | `TC-08-user-record.txt` | No plaintext password — 5 checks ok |
| TC-09 | P0 | PASS | `TC-09-desktop.png` `TC-09-mobile.png` | View profile + menus — 18 checks ok |
| TC-10 | P0 | PASS | `TC-10-form.png` `TC-10-profile.png` `TC-10-toast.png` | Edit profile — 3 checks ok |
| TC-11 | P1 | PASS | `TC-11.png` | Email read-only — 2 checks ok |
| TC-12 | P1 | PASS | `TC-12-dialog.png` | Unsaved warning — 7 checks ok |
| TC-13 | P0 | PASS | `TC-13-confirm-delete.png` `TC-13-default.png` `TC-13-filled.png` (+1 more in qa-evidence/) | Addresses CRUD — 13 checks ok |
| TC-14 | P1 | PASS | `TC-14-delete-default.png` `TC-14-empty.png` | Delete default / last — 4 checks ok |
| TC-15 | P1 | PASS | `TC-15-checkout.png` | Shared address book at checkout — 1 checks ok |
| TC-16 | P0 | PASS | `TC-16-checkout-with-cart.png` `TC-16-redirect.png` | Guards — 9 checks ok |
| TC-17 | P0 | PASS | `TC-17.png` | Open redirect — 5 checks ok |
| TC-18 | P1 | PASS | `TC-18.png` | Signed in visits auth pages — 2 checks ok |
| TC-19 | P0 | PASS | `TC-19-cart.png` | Sign out keeps cart — 4 checks ok |
| TC-20 | P1 | PASS | `TC-20.png` | Session expiry — 2 checks ok |
| TC-21 | P1 | PASS | `TC-21-drawer-in.png` `TC-21-drawer-out.png` `TC-21-menu.png` (+1 more in qa-evidence/) | Header menu and drawer — 9 checks ok |
| TC-22 | P2 | PASS | `TC-22-signin-errors-1366.png` `TC-22-signin-errors-390.png` `TC-22-_tai-khoan-1366.png` (+5 more in qa-evidence/) | Overflow/focus/errors — 14 checks ok |

## QA-NN — extra cases (reported separately; do not change the verdict)

| ID | Status | Evidence / what | Notes |
|---|---|---|---|
| QA-01 | PASS | Sign in with `+84901234567` (normalised to the 0… phone) — see TC-02 evidence | Doc UC-1 rule confirmed |
| QA-02 | PASS | Sign-up honours a safe `next` (`/dang-ky?next=/gio-hang` → `/gio-hang`) — TC-05 run | UC-2/UC-6 |
| QA-03 | PASS | A stored session without `expiresAt` reads as signed out (TC-20 run) | UC-7 |
| QA-04 | PASS | `/thanh-toan` with an item in the cart: sign-in returns to `/thanh-toan` (TC-16-checkout-with-cart.png) | Empty cart legitimately bounces to `/gio-hang` after sign-in (not a defect) |

## FAIL details

None.

## Doc drift / caveats (not failures)

- TC-21 states the mobile drawer has only two links and no name/"Đăng xuất" — matches the build and the use-case "Observation"; no drift.
- TC-16: `/thanh-toan` with an **empty** cart ends on `/gio-hang` after sign-in (the checkout empty-cart guard). The path is still honoured when the cart has items (QA-04). Suggest adding "with items in cart" to the test case.

## Not verified

- Plain-http LAN use (`crypto.subtle`) — out of scope per the test cases.
- Back-button interception while editing (documented as not possible in the App Router).
- Real-time 7-day session expiry (simulated by editing `expiresAt`, as TC-20 prescribes).
- Keyboard-only walk of every form (TC-22 checks visible focus on one tab stop plus overflow/error text only).
- Browsers other than Chromium.

## Observed checks per case (what the script asserted and saw)

### TC-01 — Sign in with email — PASS
- ok: lands on /tai-khoan (http://localhost:3000/tai-khoan)
- ok: header shows name

### TC-02 — Sign in with phone — PASS
- ok: lands on /tai-khoan
- ok: header name
- ok: +84 form also signs in (extra)

### TC-03 — Generic error — PASS
- ok: wrong pw: Email/số điện thoại hoặc mật khẩu không đúng.
- ok: password field cleared
- ok: unknown: Email/số điện thoại hoặc mật khẩu không đúng.
- ok: messages identical

### TC-04 — Empty form — PASS
- ok: 2 field errors: ["signin-identifier: !\nNhập email hoặc số điện thoại.","signin-password: !\nNhập mật khẩu."]
- ok: each error tied via aria-describedby with text
- ok: focus on first error field (signin-identifier)

### TC-05 — Sign up — PASS
- ok: lands on /tai-khoan (http://localhost:3000/tai-khoan)
- ok: header shows new name
- ok: sign-up honours next=/gio-hang (extra): http://localhost:3000/gio-hang

### TC-06 — Duplicates — PASS
- ok: dup email: ["signup-email: !\nEmail này đã được đăng ký. Hãy đăng nhập hoặc dùng email khác."]
- ok: stayed on /dang-ky
- ok: dup phone: ["signup-phone: 10 chữ số, bắt đầu bằng 0 !\nSố điện thoại này đã được đăng ký. Hãy đăng nhập hoặc dùng số khác."]
- ok: no account created (users=1)

### TC-07 — Validation — PASS
- ok: phone=912345678 rejected inline: ["signup-phone: 10 chữ số, bắt đầu bằng 0 !\nSố điện thoại gồm 10 chữ số và bắt đầu bằng 0."]
- ok: phone=091234567 rejected inline: ["signup-phone: 10 chữ số, bắt đầu bằng 0 !\nSố điện thoại gồm 10 chữ số và bắt đầu bằng 0."]
- ok: password=abcdefgh rejected inline: ["signup-password: Ít nhất 8 ký tự, gồm chữ cái và chữ số !\nMật khẩu cần có ít nhất một chữ cái và một chữ số."]
- ok: password=12345678 rejected inline: ["signup-password: Ít nhất 8 ký tự, gồm chữ cái và chữ số !\nMật khẩu cần có ít nhất một chữ cái và một chữ số."]
- ok: password=ab1 rejected inline: ["signup-password: Ít nhất 8 ký tự, gồm chữ cái và chữ số !\nMật khẩu cần ít nhất 8 ký tự."]
- ok: mismatch: ["signup-confirmPassword: !\nMật khẩu nhập lại chưa khớp."]
- ok: terms unticked: ["signup-terms: !\nBạn cần đồng ý với Điều khoản và Chính sách bảo mật để đăng ký."]
- ok: strength hint reacts: Yếu,Yếu,Mạnh

### TC-08 — No plaintext password — PASS
- ok: raw db does not contain "abc12345"
- ok: raw db does not contain demo plaintext
- ok: new user has 32-hex salt + 64-hex hash
- ok: only salt+hash password keys: id,name,email,phone,role,createdAt,passwordSalt,passwordHash
- ok: session holds no password

### TC-09 — View profile + menus — PASS
- ok: shows Nguyễn Minh Anh
- ok: shows minhanh@example.vn
- ok: shows 0901234567
- ok: shows Giới tính
- ok: shows Ngày sinh
- ok: shows Thành viên từ
- ok: avatar initials NA
- ok: desktop menu has Thông tin cá nhân
- ok: desktop menu has Cập nhật hồ sơ
- ok: desktop menu has Địa chỉ giao hàng
- ok: desktop menu has Đơn hàng của tôi
- ok: desktop menu has Đăng xuất
- ok: no dead links among /,/tai-khoan,/tai-khoan/cap-nhat,/tai-khoan/dia-chi,/don-hang 
- ok: mobile tab Thông tin
- ok: mobile tab Cập nhật
- ok: mobile tab Địa chỉ
- ok: mobile tab Đơn hàng
- ok: mobile no overflow (0)

### TC-10 — Edit profile — PASS
- ok: toast shown
- ok: header name updated
- ok: profile shows new data

### TC-11 — Email read-only — PASS
- ok: email readonly/disabled
- ok: note shown

### TC-12 — Unsaved warning — PASS
- ok: dialog shown on link click
- ok: stay keeps page
- ok: edits kept after Ở lại
- ok: Hủy with changes opens dialog
- ok: leave -> /tai-khoan (http://localhost:3000/tai-khoan)
- ok: not saved
- ok: native beforeunload prompt on reload

### TC-13 — Addresses CRUD — PASS
- ok: validation errors for bad phone/empty province: ["addr-phone: Số điện thoại gồm 10 chữ số và bắt đầu bằng 0.","addr-provinceCode: Chọn tỉnh/thành phố.","addr-street: Nhập địa chỉ cụ thể (số nhà, tên đường), ít nhất 5 ký tự."]
- ok: district options after province
- ok: ward options after district
- ok: address added
- ok: toast add
- ok: address edited
- ok: toast update
- ok: exactly one default in db (1)
- ok: toast default
- ok: default card first
- ok: delete asks confirmation
- ok: deleted
- ok: toast delete

### TC-14 — Delete default / last — PASS
- ok: dialog mentions promotion: Xóa địa chỉ giao hàng  Bạn muốn xóa địa chỉ của Nguyễn Minh Anh (Nhà riêng)?  Số 12 ngõ 68 Trần Thái Tông, Phường Dịch Vọng, Quận Cầu Giấy, Hà Nội  Đây là địa chỉ mặc định. Một địa chỉ khác sẽ trở thà
- ok: remaining promoted to default
- ok: one default (1)
- ok: empty state

### TC-15 — Shared address book at checkout — PASS
- ok: new address appears at checkout

### TC-16 — Guards — PASS
- ok: /tai-khoan -> /dang-nhap?next=%2Ftai-khoan
- ok: after sign-in returns: http://localhost:3000/tai-khoan
- ok: /tai-khoan/dia-chi -> /dang-nhap?next=%2Ftai-khoan%2Fdia-chi
- ok: after sign-in returns: http://localhost:3000/tai-khoan/dia-chi
- ok: /don-hang -> /dang-nhap?next=%2Fdon-hang
- ok: after sign-in returns: http://localhost:3000/don-hang
- ok: /thanh-toan -> /dang-nhap?next=%2Fthanh-toan
- ok: after sign-in returns: http://localhost:3000/gio-hang (empty cart may bounce to cart)
- ok: with an item in the cart, /thanh-toan -> sign-in (next=/thanh-toan) -> returns to http://localhost:3000/thanh-toan

### TC-17 — Open redirect — PASS
- ok: next=https://evil.example -> http://localhost:3000/tai-khoan
- ok: next=//evil.example -> http://localhost:3000/tai-khoan
- ok: next=/\evil.example -> http://localhost:3000/tai-khoan
- ok: next=/dang-nhap -> http://localhost:3000/tai-khoan
- ok: safe relative path honoured

### TC-18 — Signed in visits auth pages — PASS
- ok: /dang-nhap -> http://localhost:3000/tai-khoan
- ok: /dang-ky -> http://localhost:3000/tai-khoan

### TC-19 — Sign out keeps cart — PASS
- ok: goes to / (http://localhost:3000/)
- ok: header signed out
- ok: session cleared
- ok: cart item kept

### TC-20 — Session expiry — PASS
- ok: redirect: /dang-nhap?next=%2Ftai-khoan%2Fdia-chi
- ok: session without expiresAt = signed out (extra)

### TC-21 — Header menu and drawer — PASS
- ok: signed-out header link
- ok: menu has Tài khoản
- ok: menu has Đơn hàng của tôi
- ok: menu has Địa chỉ
- ok: menu has Đăng xuất
- ok: name in header
- ok: drawer signed out: link
- ok: drawer has two links
- ok: drawer: no sign-out, no name

### TC-22 — Overflow/focus/errors — PASS
- ok: /dang-nhap @390 overflow 0
- ok: /dang-ky @390 overflow 0
- ok: errors have text (not colour only): ! Nhập email hoặc số điện thoại.,! Nhập mật khẩu.
- ok: /tai-khoan @390 overflow 0
- ok: /tai-khoan/cap-nhat @390 overflow 0
- ok: /tai-khoan/dia-chi @390 overflow 0
- ok: focus indicator present: solid 3px none
- ok: /dang-nhap @1366 overflow 0
- ok: /dang-ky @1366 overflow 0
- ok: errors have text (not colour only): ! Nhập email hoặc số điện thoại.,! Nhập mật khẩu.
- ok: /tai-khoan @1366 overflow 0
- ok: /tai-khoan/cap-nhat @1366 overflow 0
- ok: /tai-khoan/dia-chi @1366 overflow 0
- ok: focus indicator present: solid 3px none

## Evidence & method

Screenshots in `qa-evidence/` are named by case ID. No trace archives were kept (no failure needed one). Test scripts lived in a scratch directory outside the repository and were deleted. Redaction: no tokens/credentials are recorded; the only account is the documented demo user.
