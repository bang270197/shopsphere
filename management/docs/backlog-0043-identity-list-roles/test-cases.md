# Test cases — API danh sách role `GET /api/v1/roles`

**Ticket:** [backlog/0043-identity-list-roles-api.md](../../backlog/0043-identity-list-roles-api.md) · **Source:** Owner (XR-01..12 = 12 tiêu chí design mục 8) + BA (XR-13..) · **Date:** 2026-12-30

## Scope
Backend `java-api`, HTTP thật trên Postgres 16, mọi request có `X-Client-Message-Id` hợp lệ. Hợp đồng: [design](../../decisions/design-list-role.md) + [ADR 0029](../../decisions/0029-list-roles-api-contract.md). "ADMIN" = token có `perms` gồm `role:read`.

| ID | Priority | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| XR-01 | P0 | ADMIN, seed 3 role | `GET /roles` | `200`, `data` là mảng, 3 phần tử theo `created_at ASC, code ASC`; seed cùng `created_at` nên thứ tự ADMIN, CUSTOMER, STAFF |
| XR-02 | P0 | Token có quyền khác nhưng không `role:read` | Gọi API | `403 FORBIDDEN` |
| XR-03 | P0 | STAFF | Gọi API | `403 FORBIDDEN` |
| XR-04 | P0 | CUSTOMER | Gọi API | `403 FORBIDDEN` |
| XR-05 | P0 | — | Không token | `401 MISSING_ACCESS_TOKEN` |
| XR-06 | P0 | Token hết hạn | Gọi | `401 ACCESS_TOKEN_EXPIRED` |
| XR-07 | P0 | Token sai chữ ký/rác | Gọi | `401 INVALID_ACCESS_TOKEN`; sai loại → `UNSUPPORTED_TOKEN_TYPE` |
| XR-08 | P0 | Xóa mềm hết role | Gọi | `200`, `data: []` (không 404) |
| XR-09 | P0 | Thêm custom role (`is_system=false`) | Gọi | Trả cả system và custom, `isSystem` đúng |
| XR-10 | P0 | Một role xóa mềm | Gọi | Role đó không có trong kết quả |
| XR-11 | P0 | Nhiều role cùng `created_at` | Gọi | Thứ tự tiếp theo `code ASC` |
| XR-12 | P1 | — | Vượt giới hạn | **Hoãn** (0036), ghi `N/A` |
| XR-13 | P0 | — | Xem body | Mỗi phần tử đúng 8 khóa `id, code, name, description, isSystem, isAssignable, createdAt, updatedAt`; không `permissions`, `deletedAt`, `version` |
| XR-14 | P0 | Role `description` NULL | Gọi | `description: null` |
| XR-15 | P0 | — | Xem thời gian | `createdAt`/`updatedAt`/`timestamp` ISO-8601 UTC (`Z`) |
| XR-16 | P0 | — | Header | `Cache-Control: no-store` (cả 200 và 403) |
| XR-17 | P0 | Thiếu header `X-Client-Message-Id` | Gọi | `400 CLIENT_MESSAGE_ID_INVALID` trước 401 |
| XR-18 | P0 | 401/403 | Đếm truy vấn | Không truy vấn bảng roles khi chưa qua authorization |
| XR-19 | P1 | ADMIN | `?page=1&keyword=x&sort=name` | `200` như không tham số (bỏ qua) |
| XR-20 | P0 | ADMIN | `POST/PUT/PATCH/DELETE /roles` | `405 METHOD_NOT_ALLOWED`, `Allow: GET` (sau 401, 403) |
| XR-21 | P0 | DB đã ở V5 có dữ liệu | Chạy V6 | `role:read` có đúng 1 bản, ADMIN có 14 quyền, STAFF/CUSTOMER 3; V1–V5 checksum nguyên; chạy lại không đổi; DB mới V1→V6 cùng kết quả |
| XR-22 | P0 | JWT ADMIN sau V6 | Đăng nhập | `perms` có `role:read`; token cấp trước V6 → 403 |
| XR-23 | P0 | ADMIN | Không N+1 | Một truy vấn cho danh sách; không JOIN permissions |
| XR-24 | P1 | — | Log | Không lộ SQL/stack trace; ArchUnit `ModuleBoundaryTest` xanh |
