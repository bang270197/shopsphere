# Backlog Tracker

**Lanes:** `Open` = PM/agents can act now · `Awaiting Owner` = built/decided, needs the Owner's commit / deploy / review / decision (NOT open work) · `Epics` = multi-ticket initiatives, check before opening a sibling · `Closed`.

> Before opening a new ticket: scan **Open + Awaiting Owner + Epics** for the same surface/feature. If a related one exists, extend it or add a phase — don't open a sibling. (pm-playbook → "Scoping discipline".)
>
> Derive the next ID from the folder (`ls backlog/ | grep -E '^[0-9]{4}' | sort | tail -1` — the grep skips this file), not from this file — it is hand-maintained and lags.

## Open — needs work

| ID | Title | Priority | Status | Agents |
|----|-------|----------|--------|--------|
| [0037](0037-frontend-api-client-correlation-captcha.md) | Frontend — API client gửi `X-Client-Message-Id`, hiện mã tham chiếu khi lỗi, CAPTCHA ở login | High | Ghi nhớ, làm sau (Owner chốt 2026-12-28) | app |
| [0036](0036-identity-auth-rate-limiting.md) | Identity — rate limiting cho API auth (429 + `Retry-After`) | Medium | Ghi nhớ, làm sau (Owner chốt 2026-12-28); chi tiết ở `decisions/CANDIDATES.md` | java-api |

## Awaiting Owner — commit / deploy / review / decision

*Built or decided; not PM/agent-actionable.*

| ID | Title | Waiting on | Detail |
|----|-------|-----------|--------|
| [0046](0046-identity-delete-role-api.md) | Identity — `DELETE /api/v1/roles/{id}` xóa mềm (chặn role đang dùng và system role), ADR 0032; không migration | Owner đọc code + `api-design-java-api.md`; rồi commit + push (chưa commit) | Built; clean verify 1849 test xanh; QA PASS 33/0/0 (+1 N/A, 0036); đua xóa/PATCH/gán mô phỏng không lệch dữ liệu; [qa-report](../docs/backlog-0046-identity-delete-role/qa-report.md) |
| [0045](0045-identity-update-role-api.md) | Identity — `PATCH /api/v1/roles/{id}` + migration V8 cột `version`, ADR 0031 | Owner đọc code + `api-design-java-api.md`; rồi merge (đã commit `db5bfa7`, đã push) | Built; clean verify 1791 test xanh; QA PASS 131/0/0 (XRU-28 N/A, 0036); đua ghi 2–16 luồng chỉ 200/409, không mất cập nhật; [qa-report](../docs/backlog-0045-identity-update-role/qa-report.md) |
| [0044](0044-identity-create-role-api.md) | Identity — `POST /api/v1/roles` + migration V7 chỉ mục `UPPER(code)`, ADR 0030 | Owner đọc code + `api-design-java-api.md`; rồi commit | Built; clean verify 1726 test xanh (3 lần ở 1717 + kiểm lại 1726); QA PASS 34/34 (XC-23 N/A, 0036) + QA-03 sửa và kiểm lại 37/37; đua ghi 54 vòng; mutation 31 mutant (survivor đều tương đương); [qa-report](../docs/backlog-0044-identity-create-role/qa-report.md) |
| [0043](0043-identity-list-roles-api.md) | Identity — `GET /api/v1/roles` + migration V6 quyền `role:read`, ADR 0029 | Owner đọc code + `api-design-java-api.md`; rồi commit | Built; clean verify 1622 test ×3 xanh; QA PASS 23/23 (XR-12 N/A, 0036) + hồi quy 0038–0042; mutation 25 mutant (survivor đều tương đương); [qa-report](../docs/backlog-0043-identity-list-roles/qa-report.md) |
| [0042](0042-identity-delete-user-api.md) | Identity — `DELETE /api/v1/users/{id}` xóa mềm + migration V5 quyền `user:delete`, ADR 0028 | Owner đọc code + `api-design-java-api.md`; rồi commit | Built; clean verify 1587 test ×3 xanh; QA PASS 38/38 + hồi quy 0038–0041 37/37; mutation 27 mutant (4 sống đều tương đương); [qa-report](../docs/backlog-0042-identity-delete-user/qa-report.md) |
| [0041](0041-identity-update-user-api-v2.md) | Identity — `PATCH /api/v1/users/{id}` theo design v2.0 (response gọn + `revokedSessions`, body rỗng → `INVALID_REQUEST`, thứ tự 404 → self → body), ADR 0027 | Owner đọc code + `api-design-java-api.md` (Compatibility `BREAKING` so với 0040: chưa có frontend dùng); rồi commit | Built; clean verify 1518 test xanh ×3 (qa); qa PASS 29/29 + QA bổ sung 7/7; đua `revokedSessions` 2–16 request song song luôn đúng tổng, đua 0040 40 vòng luôn còn ≥1 ADMIN ACTIVE; mutation 25 + 12 black-box, 0 mutant sống ngoài nhóm tương đương; chưa có 429 (0036) |
| [0035](0035-identity-captcha-api.md) | Identity — API sinh CAPTCHA `POST /api/v1/auth/captcha` + Login v2.0, ADR 0023 | Owner đọc code + `api-design-java-api.md`; rồi commit | Built; clean verify 1075 test xanh (PM độc lập + qa ×3); qa PASS 27/27; frontend login sẽ hỏng tới khi gửi CAPTCHA; `.env.example` + font Docker chuyển `ops`; chưa có rate limiting |
| [0034](0034-identity-change-password-api.md) | Identity — API đổi mật khẩu `POST /api/v1/auth/change-password`, ADR 0022 | Owner đọc code + `api-design-java-api.md`; rồi commit | Built; clean verify 1019 test xanh (qa ×3); qa PASS 32/32; CP-23 (500 thay vì 503) chấp nhận như 0033; chưa có rate limiting, frontend |
| [0033](0033-identity-auth-me-api.md) | Identity — API lấy user hiện tại `GET /api/v1/auth/me`, ADR 0021 | Owner đọc code + `api-design-java-api.md`; quyết QA-01 (503 sau khi DB khởi động lại, lỗi kế thừa 0031/0032); rồi commit | Built; clean verify 967 test xanh (PM độc lập + qa ×3); qa PASS 26/26, đã thử lỗi DB; chưa có rate limiting, frontend |
| [0032](0032-identity-logout-api.md) | Identity — API đăng xuất mọi thiết bị `POST /api/v1/auth/logout` + bộ xác thực Bearer tối thiểu, ADR 0020 | Owner đọc code + `api-design-java-api.md`; quyết rate limiting (gộp), thu hồi access token ngay; rồi commit | Built; clean verify 926 test xanh (PM độc lập + qa ×3); qa PASS 36/36; chưa kiểm đường 503 và build trong `backend/` thật |
| [0031](0031-identity-login-api.md) | Identity — API đăng nhập `POST /api/v1/auth/login` (JWT, cookie refresh token, khóa 5 lần/15 phút), ADR 0019 | Owner đọc code + `api-design-java-api.md`; quyết F-3 (`lower()` Unicode) và việc rate limiting; rồi commit | Built; clean verify 871 test xanh (PM độc lập); qa PASS 52/52 + 16/16, mutation 70/74 bị bắt (2 lỗ test đã bịt); chưa có rate limiting |
| [0030](0030-logging-and-request-correlation.md) | Log4j2 (`@Log4j2`) và mã tương quan request `X-Client-Message-Id` bắt buộc (ADR 0018) | Owner đọc code; quyết có sửa ngay QA-10 (P3) không; rồi commit | Built; clean verify 738 test xanh ×3; qa PASS 44/44 + hồi quy 0029 12/12 + 0028 Phase 3 3/3; 1 lỗi P3 (log status), xem Outcome |
| [0029](0029-base-controller.md) | Refactor — `BaseController` (ADR 0016) và `@ApiVersion` (ADR 0017) | Owner đọc code; xem ghi chú lỗi chập chờn của `AcceptHeaderRealHttpTest` (xử lý ở 0030); rồi commit | Built; clean verify 550 test xanh ở lần chạy thứ hai và thứ ba (lần đầu của PM có 1 lỗi chập chờn chưa rõ nguyên nhân); qa PASS (hồi quy trong lượt 0030) |
| [0028](0028-identity-register-api.md) | Identity — API đăng ký `POST /api/v1/auth/register` (CUSTOMER), ADR 0015 | Owner đọc code + `api-design-java-api.md`; xóa `Register.md`; rồi commit | Built; clean verify 536 test xanh; qa PASS Phase 1 52/52 và Phase 2 8/8; Phase 3 (TC-61..63) qa PASS 3/3 |
| [0027](0027-api-foundation-envelope-errorcode.md) | API foundation — dạng bao, ErrorCode, `/api/v1`, JSON chặt, BCrypt, MapStruct, V4 (ADR 0015) | Owner đọc code + `02-identity-data-model.md`, rồi commit | Built; clean verify 226 test xanh; qa PASS 25/0/0 (có thử phá bản sao); F8 (actuator) chấp nhận, xem ticket |
| [0026](0026-identity-security-principles-entities.md) | Identity — nguyên tắc bảo mật vào entity (`refresh_tokens` V3, `@SQLRestriction`, 22 sự kiện, quyền chỉ-ADMIN), ADR 0013 | Owner đọc code + `02-identity-data-model.md`, rồi commit | Built; clean verify 119 test xanh; qa PASS 24/0/0 (có thử phá bản sao); rulings và việc cho service trong ticket |
| [0025](0025-identity-entity-finalization.md) | Identity — hoàn thiện entity (cột hồ sơ, hành vi nghiệp vụ), ADR 0011 | Owner đọc code + `02-identity-data-model.md`, rồi commit | Built; clean verify 94 test xanh; qa PASS 30/0/0; xem rulings và danh sách việc cho service trong ticket |

## Epics

Multi-ticket initiatives. **Before opening a new related ticket, attach it here as a phase instead of spawning a loose sibling.**

### ShopSphere MVP

Phases: **1 skeletons** (0001 backend, 0002 frontend) → 2 infrastructure (Docker Compose, Nginx, HTTPS; `ops`) → 3 MVP modules (identity, catalog, cart, order, inventory, payment + their pages) → 4 split microservices. MVP scope is still to be confirmed by the Owner.

| ID | Title | Lane |
|----|-------|------|
| 0001 | Backend skeleton | Closed |
| 0002 | Frontend skeleton | Closed |
| 0003 | Rename schema `order` → `orders` | Closed |
| 0004 | Default API port 8081 | Closed |

### ShopSphere Storefront UI

Customer-facing prototype on mock data, built in `frontend/`; the mock types become the draft API contract. Phases: 1 foundation + home → 2 discovery → 3 buying → 4 account → 5 admin. Design: ticket 0005.

| ID | Title | Lane |
|----|-------|------|
| 0005 | Design + phase plan | Open (approved) |
| 0006 | Phase 1 — foundation + home | Closed |
| 0007 | Phase 2a — product listing, categories, search | Closed |
| 0008 | Phase 2b — product detail page | Closed |
| 0009 | Phase 3a — cart page | Closed |
| 0010 | Phase 3b — checkout, order model, state machine, COD | Closed |
| 0011 | Phase 3c — ten order states, mock gateway, state gallery | Closed |
| 0012 | Phase 4 — customer account | Closed |
| 0013 | Order list (`/don-hang`) | Closed |
| 0014 | Order detail (`/don-hang/[ma]`) | Closed |
| 0015 | Order tracking (`/don-hang/[ma]/theo-doi`) | Closed |
| 0016 | MVP scope hygiene | Closed |

### ShopSphere Identity & RBAC

Backend thật cho module `identity`, làm từng lát một (mục đích học tập, comment tiếng Việt — ADR 0006, RBAC chuẩn — ADR 0007). Thiết kế: `docs/superpowers/specs/2026-12-22-identity-rbac-design.md`. Plan lát 1: `docs/superpowers/plans/2026-12-22-identity-rbac-foundation.md`. Mỗi lát sau có plan và ticket riêng sau khi lát trước xong.

| Lát | Nội dung | Lane |
|---|---|---|
| 1 — [0024](0024-identity-rbac-foundation.md) | Nền RBAC: migration V2, entity, repository, tài liệu dữ liệu (Phase 4: theo Design v1.0) | Closed |
| 1b — [0025](0025-identity-entity-finalization.md) | Hoàn thiện entity: hồ sơ khách, hành vi `User`/`Role`, `REGISTERED` | Awaiting Owner |
| 1c — [0026](0026-identity-security-principles-entities.md) | Nguyên tắc bảo mật vào entity (ADR 0013) | Awaiting Owner |
| 1d — [0027](0027-api-foundation-envelope-errorcode.md) | Hạ tầng API dùng chung (ADR 0015) | Awaiting Owner |
| 2 — [0028](0028-identity-register-api.md) | Đăng ký `POST /api/v1/auth/register` (chỉ tạo CUSTOMER) | Awaiting Owner |
| 2b | Command bootstrap ADMIN đầu tiên (ADR 0012) | chưa mở |
| 3 — [0031](0031-identity-login-api.md) | Đăng nhập `POST /auth/login` (access JWT 15 phút + refresh token, khóa tạm 5 lần/15 phút, sự kiện) | Awaiting Owner |
| 4 | Xác thực mỗi request, `@PreAuthorize` theo quyền | chưa mở |
| 4/5 — [0033](0033-identity-auth-me-api.md) | `GET /auth/me` (user hiện tại, vai trò từ DB; ADR 0021) | Awaiting Owner |
| 5 | Hồ sơ của tôi `PUT /me` | chưa mở |
| 6a — [0032](0032-identity-logout-api.md) | Đăng xuất mọi thiết bị + bộ xác thực Bearer tối thiểu (ADR 0020) | Awaiting Owner |
| 6b | Làm mới token (xoay vòng, phát hiện dùng lại; kiểm thử đồng thời với logout) | chưa mở |
| 7 — [0034](0034-identity-change-password-api.md) | Đổi mật khẩu (thu hồi refresh token, sự kiện `PASSWORD_CHANGED`; ADR 0022) | Awaiting Owner |
| 7b — [0035](0035-identity-captcha-api.md) | CAPTCHA cho login: sinh CAPTCHA + Login v2.0 (ADR 0023) | Awaiting Owner |
| 8 | Quản trị người dùng (gán/thu hồi vai trò, bảo vệ ADMIN cuối cùng, khóa tuần tự dùng chung với lát 2b) | chưa mở |
| 9 | Quản trị vai trò và quyền | chưa mở |
| 10 | Xem nhật ký bảo mật | chưa mở |

### ShopSphere Admin

Back-office on the same mock adapter, under `/admin/**`: 0017 foundation + dashboard → 0018 categories → 0019 products → 0020 inventory → 0021 orders → 0022 fulfilment → 0023 staff & permissions. All gated by permissions defined in 0017.

| ID | Title | Lane |
|----|-------|------|
| 0017–0023 | Admin foundation, categories, products, inventory, orders, fulfilment, staff & permissions | Closed |

## Closed

| ID | Title | Closed |
|----|-------|--------|
| [0001](0001-backend-modular-monolith-skeleton.md) | Backend skeleton — Spring Boot Modular Monolith | 2026-12-12 |
| [0002](0002-frontend-nextjs-skeleton.md) | Frontend skeleton — Next.js + TypeScript + Tailwind | 2026-12-12 |
| [0003](0003-backend-rename-order-schema.md) | Rename Postgres schema `order` → `orders` | 2026-12-12 |
| [0004](0004-default-api-port-8081.md) | Default backend port 8080 → 8081 | 2026-12-12 |
| [0006](0006-storefront-phase1-foundation-home.md) | Storefront phase 1 — foundation + home page | 2026-12-22 |
| [0007](0007-storefront-phase2-product-listing.md) | Storefront phase 2a — product listing, categories, search | 2026-12-22 |
| [0008](0008-storefront-phase2b-product-detail.md) | Storefront phase 2b — product detail page | 2026-12-22 |
| [0009](0009-storefront-phase3a-cart-page.md) | Storefront phase 3a — cart page | 2026-12-22 |
| [0010](0010-storefront-phase3b-checkout.md) | Storefront phase 3b — checkout, order engine, COD | 2026-12-22 |
| [0011](0011-storefront-phase3c-payment-results.md) | Storefront phase 3c — ten order states, mock gateway, state gallery | 2026-12-22 |
| [0012](0012-storefront-phase4-customer-account.md) | Storefront phase 4 — customer account | 2026-12-22 |
| [0013](0013-storefront-phase5-order-list.md) | Storefront — customer order list | 2026-12-22 |
| [0014](0014-storefront-order-detail.md) | Storefront — order detail page | 2026-12-22 |
| [0015](0015-storefront-order-tracking.md) | Storefront — order tracking screen | 2026-12-22 |
| [0016](0016-storefront-mvp-scope-hygiene.md) | Storefront — MVP scope hygiene (no ratings/returns wording) | 2026-12-22 |
| [0017](0017-admin-foundation-dashboard.md) | Admin foundation — staff sign-in, roles/permissions, shell, dashboard | 2026-12-22 |
| [0018](0018-admin-categories.md) | Admin — category management | 2026-12-22 |
| [0019](0019-admin-products.md) | Admin — product management (SKU, variants, images, hide) | 2026-12-22 |
| [0020](0020-admin-inventory.md) | Admin — inventory (on-hand/reserved/available, adjustments, holds) | 2026-12-22 |
| [0021](0021-admin-orders.md) | Admin — order management | 2026-12-22 |
| [0022](0022-admin-fulfilment.md) | Admin — fulfilment (prepare, hand over, deliver, complete) | 2026-12-22 |
| [0023](0023-admin-staff-permissions.md) | Admin — staff accounts, roles and permissions | 2026-12-22 |
| [0024](0024-identity-rbac-foundation.md) | Identity — nền dữ liệu RBAC theo Design v1.0 (ADR 0009), Lombok, entity base, enum | 2026-12-22 |
| [0038](0038-identity-list-users-api.md) | Identity — API danh sách user `GET /api/v1/users`, ADR 0024 | 2026-12-28 |
| [0039](0039-identity-get-user-detail-api.md) | Identity — API chi tiết user `GET /api/v1/users/{id}`, ADR 0025 | 2026-12-28 |
| [0040](0040-identity-update-user-api.md) | Identity — API cập nhật user `PATCH /api/v1/users/{id}`, ADR 0026 | 2026-12-28 |
