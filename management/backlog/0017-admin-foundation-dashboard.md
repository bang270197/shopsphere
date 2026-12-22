# Backlog 0017: Admin foundation — staff sign-in, roles and permissions, admin shell, dashboard

**Status:** Done (Owner duyệt 2026-12-22)  ·  **Priority:** High  ·  **Surfaces:** app  ·  **Opened:** 2026-12-12
**Epic:** ShopSphere Admin (back-office, mock data) — tickets 0017–0023

## Context
Owner's admin requirements (2026-12-12). Admin lives under `/admin/**` in `frontend/`, desktop-first (usable down to tablet), all Vietnamese, same design tokens as the storefront but denser and calmer. It runs on the same mock adapter and persisted stores as the storefront, so changes made here show up there. **Read first:** 0010 (order/stock/payment contract), 0011 (state catalogue + labels), 0017 (staff session, roles, permission model, admin shell) — every admin screen obeys its permission guard. **Never expose raw status codes; keep order status and payment status separate; never infer delivery from payment; no reviews/returns/complaints (outside the MVP).** **Auto-persisted:** No — Owner supplied the requirements.

## Requirements (Owner) — Dashboard (Tổng quan)
Total orders · orders awaiting processing · orders in delivery · total products · low-stock products · basic order statistics.

## PM calls (Owner may override)
- **Staff identity (separate from customers):** `Staff { id, name, email, phone, role: "ADMIN" | "STAFF", active, permissions[], createdAt, lastLoginAt }`. Seeded in the mock: 1 Admin, 3 Staff (one deactivated). Sign-in at `/admin/dang-nhap` (email + password, same salted-hash approach as 0012, no plaintext), staff session in its own storage key with an 8-hour expiry; **a customer session never grants admin access and a staff session never acts as a customer.** Deactivated account → refused with "Tài khoản đã bị vô hiệu hóa". The session is re-validated against the account on each navigation, so deactivation or permission changes take effect without waiting for expiry. Demo credentials listed in the frontend README as demo-only.
- **Permissions (one list, one pure `can(staff, permission)`):** `dashboard.view`, `products.view`, `products.manage`, `categories.manage`, `inventory.view`, `inventory.adjust`, `orders.view`, `orders.manage`, `fulfilment.manage`, `staff.view`, `staff.manage`. **Defaults by role:** ADMIN = all (locked); STAFF = `dashboard.view`, `products.view`, `inventory.view`, `orders.view`, `orders.manage`, `fulfilment.manage`. Per-account overrides are built in 0023 on this same model (`permissions[]` is the effective set; "manage" implies its "view").
- **Guards:** not signed in → `/admin/dang-nhap?next=` (same-site relative paths only); signed in but lacking the permission → a clear 403 page "Bạn không có quyền truy cập chức năng này" (not a 404); the menu shows only permitted entries; every adapter admin function re-checks the permission and throws a typed `FORBIDDEN` (UI checks are convenience, the adapter is the authority).
- **Shell:** left sidebar (Tổng quan, Sản phẩm, Danh mục, Tồn kho, Đơn hàng, Xử lý giao hàng, Nhân viên & phân quyền), top bar with staff name, role badge, "Xem cửa hàng", "Đăng xuất"; not shown in the customer header; unbuilt sections are clean "Trang đang được xây dựng" pages until their ticket lands. The 0006 `/admin` placeholder is replaced.
- **Dashboard (`dashboard.view`)** — pure, tested `dashboardStats(orders, products, inventory, now)`; definitions are stated on the cards:
  - Tổng số đơn hàng = all orders (every status).
  - Đơn hàng chờ xử lý = status `CONFIRMED` (confirmed, staff have not started preparing).
  - Đơn hàng đang giao = status `SHIPPED`.
  - Tổng số sản phẩm = all products, with "N đang ẩn".
  - Sản phẩm sắp hết hàng = number of SKUs with `LOW_STOCK` and, separately, `OUT_OF_STOCK` (by reservation-aware *available*), linking to the inventory screen filtered.
  - **Basic order statistics:** orders by status (labelled bars with counts and an accessible table alternative; only statuses with orders, all labels Vietnamese) and orders per day for the last 14 days (column chart with an accessible table). No revenue figures (not requested).
  - Cards link to their screens only if the staff may open them.
- No general audit-log screen (not requested).

## Plan
- app: design plan first; build the staff store/adapter functions, guards, shell, dashboard. Tests: `can()` truth table, guards (unauth, forbidden, deactivated, expired), customer/staff session isolation, session re-validation after deactivation, `dashboardStats` against fixtures (every status, empty data, hidden products, low/out SKUs), no raw codes in the DOM.
- Out of scope: the other admin screens, backend.

## Verification
`npm run lint`, `npm test` (counts), `npm run build`; dev smoke signed in as the seeded Admin **and** as a seeded Staff (permission differences visible); screenshots (desktop ~1366px and ~1024px) of each screen, its empty/error states and its dialogs; PM re-runs lint/test and spot-checks the rules called out above.

## Outcome
- Built (`frontend/src`): `lib/models/{staff,admin}.ts`, `lib/permissions.ts` (11 permissions, `can()`, implied-view), `lib/mock/staff.ts` (4 seeded accounts, salted digests), `lib/labels/admin.ts`, `lib/api/{staff,staffSession,dashboardStats}.ts` (+ `requireStaffCan`, `staffSignIn/Out`, `getStaffSession`, `peekStaffAccess`, `getDashboardStats`), `mockDb.staff[]` with legacy migration, error codes `FORBIDDEN`/`ACCOUNT_DISABLED`; `features/admin/*` (AdminFrame, adminNav + `permissionForPath`, StaffSignInForm, DashboardPage + charts, ForbiddenPage, AdminUnderConstruction); `components/ShopChrome.tsx` (storefront header/footer hidden under `/admin`); routes `/admin`, `/admin/dang-nhap` and six under-construction sections; README "Back-office" with demo-only staff credentials.
- Verified via (agent): tsc/lint clean; 877 tests / 61 files (112 new); build green (32 pages); browser flows with 0 console errors: guard redirect with `next`; Admin sees 7 entries, Staff 6 and a 403 page inside the shell for staff management; wrong password generic, deactivated account refused; staff session cannot open `/tai-khoan` and customer session cannot open `/admin`; deactivating in storage ends the session at the next navigation with the "vo-hieu" notice; reduced permissions hide/lock correctly. The browser run caught a real bug (double redirect lost the reason) — fixed and covered by a test. Dashboard figures from seeds: 15 orders, 2 awaiting processing, 2 in delivery, 40 products, 6 SKUs low, 9 out.
- Verified via (PM, independent): `npm run lint` exit 0; `npm test` 61 files / 877 passed; `npm run build` exit 0; no dev server left. PM did not view screenshots (agent viewed 1366, 1024, 390, 403 and sign-in notice; sign-in button width fix not re-shot).
- Contract (draft, accepted): `Staff`, `Permission`, `StaffSession {staffId, expiresAt}` (own key `shopsphere.staff-session`, 8 h, real clock), `DashboardStats`; `getDashboardStats` needs only `dashboard.view` and returns counts, not order rows; later tickets call `requireStaffCan`, `ADMIN_NAV`, `permissionForPath` instead of re-deriving permissions.
- Decisions/notes: no hidden-product flag yet (`DashboardProduct.hidden` optional; 0019 wires it); `categories.manage` does not imply `products.view`, so the Danh mục menu needs `products.view`; a Staff with custom permissions lacking the dashboard lands on the first allowed section and sees 403 at `/admin`; new `ly-do` sign-in param (`het-han`/`vo-hieu`); proposed inventory filter URL `/admin/ton-kho?tinh-trang=sap-het|het-hang` for 0020; per-day chart uses the real clock so the series shifts day to day; `lastLoginAt` updated but not displayed. Demo staff credentials are in the README.
- Harness delta: a mocked-router unit test cannot catch sequential redirect effects — always run guard work in a real browser; scratchpad `cdpkit.mjs` works as is.
