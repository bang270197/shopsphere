# ShopSphere frontend

Next.js (App Router) · React · TypeScript (strict) · Tailwind CSS v4. See `documents/` for architecture and conventions.

## Setup

```bash
npm install
```

Browser-visible config (optional; defaults shown). Names come from `../.env.example`:

```
NEXT_PUBLIC_API_BASE_URL=http://localhost:8081/api
NEXT_PUBLIC_SITE_URL=http://localhost:3000
```

Put overrides in `frontend/.env.local`. Never put secrets in `NEXT_PUBLIC_*` values.

## Commands

| Command | What it does |
|---|---|
| `npm run dev` | Dev server on http://localhost:3000 |
| `npm run build` | Production build |
| `npm start` | Serve the production build on :3000 |
| `npm run lint` | ESLint |
| `npm test` | Vitest (jsdom + Testing Library) |

Note: `next/font/google` downloads fonts at build time, so the first build needs internet access.

## Layout

```
src/app/              routes and layout
src/components/       shared UI
src/features/<name>/  catalog, cart, checkout, order, payment, identity
src/lib/api/          typed fetch client and ApiError ({code,message,details})
```

## Customer account (mock, ticket 0012)

Screens: `/dang-nhap`, `/dang-ky`, `/tai-khoan` (profile), `/tai-khoan/cap-nhat` (edit profile), `/tai-khoan/dia-chi` (addresses). `/tai-khoan/**` and `/thanh-toan` need a session and otherwise redirect to `/dang-nhap?next=…`.

**Demo account (demo only, mock backend):** email `minhanh@example.vn` or phone `0901234567`, password `matkhau123`. It exists only in the mock seed (`src/lib/mock/users.ts`); the app UI never prints it.

The mock keeps accounts in `localStorage` (`shopsphere.mock-db`) with a random salt and a salted SHA-256 digest (`crypto.subtle`), never a plaintext password. That is mock-only: the real backend must use a slow hash (bcrypt/argon2) and a stateless JWT with the `CUSTOMER` / `ADMIN` roles. `crypto.subtle` needs https or `localhost`. Sessions last 7 days; signing out keeps the cart. Reset everything by clearing the site's storage.

## Back-office (mock, ticket 0017)

Staff sign in at `/admin/dang-nhap` (email and password); everything under `/admin/**` needs a staff session. Staff accounts are a separate identity from customers: a customer session never opens the admin and a staff session never acts as a customer. The staff session has its own storage key (`shopsphere.staff-session`), lasts 8 hours and is re-validated against the account on every navigation, so deactivating an account or changing its permissions takes effect at once. A signed-in staff member without the permission for a section sees the "Bạn không có quyền truy cập chức năng này" page; the menu lists only the sections they may open, and every admin adapter function re-checks the permission and throws a typed `FORBIDDEN`.

**Demo staff accounts (demo only, mock backend; they exist only in `src/lib/mock/staff.ts`, the UI never prints them):**

| Role | Email | Password | Notes |
|---|---|---|---|
| Quản trị viên (Admin) | `admin@shopsphere.vn` | `quantri123` | every permission |
| Nhân viên (Staff) | `thuha@shopsphere.vn` | `nhanvien123` | default Staff permissions |
| Nhân viên (Staff) | `minhquan@shopsphere.vn` | `nhanvien123` | default Staff permissions |
| Nhân viên (Staff), deactivated | `thilan@shopsphere.vn` | `nhanvien123` | sign-in is refused with "Tài khoản đã bị vô hiệu hóa" |

Passwords are kept as a random salt plus a salted SHA-256 digest only (mock-only; the real backend must use bcrypt/argon2 and a JWT). Staff default permissions: `dashboard.view`, `products.view`, `inventory.view`, `orders.view`, `orders.manage`, `fulfilment.manage`. Sections other than Tổng quan are "Trang đang được xây dựng" pages until their tickets (0018–0023) land.
