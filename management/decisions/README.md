# ADRs — Architecture Decision Records

One file per decision, numbered `NNNN-kebab-case-title.md`. These record *why* the workspace and its operating model are the way they are — the durable "why not the other way" that would otherwise be lost in chat.

Owner-governed. Anything cross-cutting — operating model, agent/workflow conventions, permissions, tooling policy — belongs here. Tactical work items go to `../backlog/`; this folder is for decisions.

**Numbering:** `0000` is the retroactive baseline capturing pre-existing principles. Forward decisions increment from `0001`. When a decision is reversed, mark the old ADR `Superseded by NNNN` rather than deleting it.

**Pending / unmade decisions** live in [CANDIDATES.md](CANDIDATES.md).

## Template

```markdown
# ADR NNNN: <title>

**Status:** Proposed | Accepted | Superseded by <ADR-NNNN>
**Date:** YYYY-MM-DD
**Owner:** <the Owner>

## Context
What situation forced this decision. What's non-obvious. What constraints matter.

## Decision
What we're doing. One or two sentences, no hedging.

## Alternatives considered
- **<alt>:** why not

## Consequences
What becomes easier. What becomes harder. What we'll need to watch.
```

## Index

| ADR | Decision | Date |
|---|---|---|
| [0000](0000-baseline-operating-principles.md) | Baseline — PM never codes, file board, kebab/ALL_CAPS naming | 2026-01-01 |
| [0001](0001-multi-harness-agent-definitions.md) | One agent definition, three harnesses — `agents/` + a generator | 2026-09-06 |
| [0002](0002-monorepo-layout.md) | Monorepo `projects/shopsphere/` replaces separate java-api/app projects | 2026-12-12 |
| [0003](0003-modular-monolith-first.md) | Modular Monolith first, microservices later | 2026-12-12 |
| [0004](0004-technology-stack.md) | Stack: Next.js + Spring Boot 3 + Postgres/Flyway + Docker Compose/Nginx | 2026-12-12 |
| [0005](0005-git-workflow-and-repo-boundary.md) | Git workflow; only `projects/shopsphere/` goes to GitHub, `management/` stays local | 2026-12-12 |
| [0006](0006-vietnamese-javadoc-comment-convention.md) | Javadoc tiếng Việt ngắn gọn cho mỗi class và method | 2026-12-22 |
| [0007](0007-rbac-standard-model.md) | Phân quyền theo RBAC chuẩn (users, roles, permissions, role_permissions, user_roles) | 2026-12-22 |
| [0008](0008-lombok-for-entities.md) | Dùng Lombok cho entity/DTO (cấm `@Data` và `@EqualsAndHashCode` tự động trên entity) | 2026-12-22 |
| [0009](0009-adopt-identity-access-design-v1.md) | Dùng "Identity & Access Database Design v1.0" làm thiết kế gốc (6 bảng, UUID, soft delete, mã quyền `resource:action`) | 2026-12-22 |
| [0010](0010-reconcile-coding-conventions.md) | Đối chiếu bộ quy ước code tham khảo: lấy `ErrorCode`/`@FieldDefaults`/MapStruct/validator, bỏ `ApiResponse` và `IXxxService` | 2026-12-22 |
| [0011](0011-customer-profile-columns-stay-in-users.md) | Cột hồ sơ khách ở lại `users`; username do người dùng nhập; thêm sự kiện `REGISTERED` | 2026-12-22 |
| [0012](0012-adopt-bootstrap-admin-design.md) | Tạo ADMIN đầu tiên bằng command bootstrap (không tạo lúc khởi động, không qua API công khai) | 2026-12-22 |
| [0013](0013-identity-security-principles.md) | Sáu nguyên tắc bảo mật Identity; JWT access 15 phút + refresh token; `@SQLRestriction` cho soft delete | 2026-12-22 |
| [0014](0014-management-lives-in-the-product-repo.md) | `management/` nằm cùng repo sản phẩm công khai trên GitHub (thay ADR 0005, bố cục của ADR 0002) | 2026-12-23 |
| [0015](0015-register-api-contract-and-api-conventions.md) | Hợp đồng API đăng ký; `/api/v1`, dạng bao response, không tái dùng username/email, `USER_REGISTERED` | 2026-12-23 |
| [0016](0016-base-controller.md) | Controller kế thừa `BaseController` (tiêm `ApiResponseFactory` bằng setter ở lớp cha) | 2026-12-23 |
| [0017](0017-api-versioning-per-controller.md) | Phiên bản API theo từng controller bằng `@ApiVersion` (mặc định v1) | 2026-12-23 |
| [0018](0018-logging-log4j2-and-request-correlation.md) | Log4j2 với `@Log4j2`; mã tương quan `requestId` và `X-Client-Message-Id` | 2026-12-23 |
| [0019](0019-login-api-contract.md) | Hợp đồng API đăng nhập, khóa 5 lần/15 phút, cookie refresh token, JWT có `roles` và `perms` | 2026-12-24 |
| [0020](0020-logout-api-contract.md) | Hợp đồng API đăng xuất (mọi thiết bị) dùng `refresh_tokens`, bộ xác thực Bearer tối thiểu, mã lỗi token, rate limiting để sau | 2026-12-25 |
| [0021](0021-auth-me-api-contract.md) | Hợp đồng API `GET /auth/me`: user xóa mềm 403, khóa tạm vẫn 200, thông điệp tiếng Việt, mở rộng bộ xác thực Bearer | 2026-12-25 |
| [0022](0022-change-password-api-contract.md) | Hợp đồng API đổi mật khẩu: dùng `refresh_tokens`, mã lỗi mới, khóa dòng user, rate limiting và frontend để sau | 2026-12-25 |
| [0023](0023-captcha-api-contract.md) | Hợp đồng API CAPTCHA + Login v2.0: hoãn rate limiting, gộp một mã `CAPTCHA_INVALID`, CAPTCHA kiểm trước và không tính đếm sai, chỉ in-memory | 2026-12-27 |
| [0024](0024-list-users-api-contract.md) | Hợp đồng API `GET /users`: quyền `user:read` theo claim `perms`, hoãn rate limiting, lọc `status` theo cột DB | 2026-12-28 |
| [0025](0025-get-user-detail-api-contract.md) | Hợp đồng API `GET /users/{id}`: mã lỗi mới `INVALID_UUID`/`USER_NOT_FOUND`, hoãn rate limiting, quyền theo claim `perms`, `status` theo cột DB | 2026-12-28 |
| [0026](0026-update-user-api-contract.md) | Hợp đồng API `PATCH /users/{id}`: mã lỗi mới, bảng `refresh_tokens`, hoãn rate limiting, thứ tự kiểm tra, bảo vệ ADMIN cuối, sự kiện bảo mật | 2026-12-28 |
| [0027](0027-update-user-api-v2-contract.md) | `PATCH /users/{id}` v2.0: response gọn có `revokedSessions`, body rỗng → `INVALID_REQUEST`, thứ tự 404 → self → validate body, chỉ kiểm permission (thay một phần ADR 0026) | 2026-12-29 |
| [0028](0028-delete-user-api-contract.md) | Hợp đồng API `DELETE /users/{id}` (xóa mềm): migration V5 quyền `user:delete`, sự kiện `ACCOUNT_DELETED`, chỉ kiểm permission, thứ tự 404 → self, hoãn rate limiting | 2026-12-29 |
| [0029](0029-list-roles-api-contract.md) | Hợp đồng API `GET /roles`: migration V6 quyền `role:read`, chỉ kiểm permission, trả đúng DB (ADMIN `is_assignable=true`), hoãn rate limit |
| [0030](0030-create-role-api-contract.md) | Hợp đồng API `POST /roles`: migration V7 chỉ mục `UPPER(code)`, mã lỗi `ROLE_CODE_ALREADY_EXISTS`, chỉ kiểm permission, `{}` → `VALIDATION_ERROR`, hoãn rate limit |
| [0031](0031-update-role-api-contract.md) | Hợp đồng API `PATCH /roles/{id}`: migration V8 cột `version` (khóa lạc quan), thứ tự kiểm tra theo design (body trước 404), no-op không audit, `INVALID_UUID` trung tính, hoãn rate limit |
| [0032](0032-delete-role-api-contract.md) | Hợp đồng API `DELETE /roles/{id}`: xóa mềm tăng `version`, chặn role đang dùng và system role, khóa `FOR UPDATE`, không migration mới, hoãn rate limit |

Tài liệu tham chiếu (không đánh số): [ShopSphere_Identity_Access_Database_Design_v1.0.md](ShopSphere_Identity_Access_Database_Design_v1.0.md) (thiết kế dữ liệu identity) · [ShopSphere_Bootstrap_ADMIN_Design_v1.0.md](ShopSphere_Bootstrap_ADMIN_Design_v1.0.md) (cách tạo ADMIN đầu tiên, xem ADR 0012) · [CODING_CONVENTIONS.md](CODING_CONVENTIONS.md) (phong cách code của dự án tham khảo; bản áp dụng ở `backend/documents/coding-conventions.md`, xem ADR 0010).
