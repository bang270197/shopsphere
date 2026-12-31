# Test cases — API tạo role `POST /api/v1/roles`

**Ticket:** [backlog/0044-identity-create-role-api.md](../../backlog/0044-identity-create-role-api.md) · **Source:** Owner (XC-01..24 = 24 tiêu chí design mục 13) + BA (XC-25..) · **Date:** 2026-12-31

## Scope
Backend `java-api`, HTTP thật trên Postgres 16, mọi request có `X-Client-Message-Id` hợp lệ. Hợp đồng: [design](../../decisions/design-create-role.md) + [ADR 0030](../../decisions/0030-create-role-api-contract.md). "ADMIN" = token có `perms` gồm `role:manage`.

| ID | Priority | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| XC-01 | P0 | ADMIN | `POST /roles` `{code:"ORDER_MANAGER",name,description}` | `201`; `data` đúng 8 khóa; `isSystem=false`, `isAssignable=true`; `Location=/api/v1/roles/{id}`; `no-store`; DB có 1 dòng |
| XC-02 | P0 | Token có `role:read` nhưng không `role:manage` | Gọi | `403 FORBIDDEN`, không tạo role |
| XC-03 | P0 | STAFF | Gọi | `403` |
| XC-04 | P0 | CUSTOMER | Gọi | `403` |
| XC-05 | P0 | — | Không token | `401 MISSING_ACCESS_TOKEN` |
| XC-06 | P0 | Token hết hạn / xấu / sai loại | Gọi | `401` đúng mã (`ACCESS_TOKEN_EXPIRED`, `INVALID_ACCESS_TOKEN`, `UNSUPPORTED_TOKEN_TYPE`) |
| XC-07 | P0 | ADMIN | Không body | `400 INVALID_REQUEST` (cũng JSON hỏng/không phải object) |
| XC-08 | P0 | ADMIN | `{}` | `400 VALIDATION_ERROR` |
| XC-09 | P0 | ADMIN | Thiếu/`null` `code` hoặc `name` | `400 VALIDATION_ERROR` |
| XC-10 | P0 | ADMIN | `code` `ORD`, 51 ký tự, `ORDER-MANAGER`, `ORDER MANAGER`, `ORDER@X`, ký tự Unicode | `400 VALIDATION_ERROR` mỗi ca |
| XC-11 | P0 | ADMIN | `name` 101 ký tự; `name` toàn khoảng trắng | `400 VALIDATION_ERROR`; 100 ký tự → `201` |
| XC-12 | P0 | ADMIN | `description` 256 ký tự | `400 VALIDATION_ERROR`; 255 → `201` |
| XC-13 | P0 | ADMIN | `code="  order_manager  "`, `name="  Order Manager  "` | `201`, code `ORDER_MANAGER`, name `Order Manager` đã trim |
| XC-14 | P0 | ADMIN | `code` chữ thường | Lưu UPPERCASE |
| XC-15 | P0 | Role `ORDER_MANAGER` đã có | Tạo lại (cả `order_manager`) | `409 ROLE_CODE_ALREADY_EXISTS`, không thêm dòng/audit |
| XC-16 | P0 | Role đã xóa mềm | Tạo cùng code | `409 ROLE_CODE_ALREADY_EXISTS` |
| XC-17 | P0 | — | `code` `ADMIN`/`staff`/`Customer` | `409` |
| XC-18 | P0 | ADMIN | Gửi `isSystem` hoặc `isAssignable` | `400 UNSUPPORTED_FIELD`, không tạo |
| XC-19 | P0 | ADMIN | Gửi `permissions`, `id`, `createdAt`, `updatedAt`, `deletedAt` | `400 UNSUPPORTED_FIELD` |
| XC-20 | P0 | ADMIN | Nhiều request (2–16, nhiều vòng) cùng code đồng thời | Đúng một `201`, còn lại `409`, không `500`, 1 role, 1 audit |
| XC-21 | P0 | — | Xem `user_security_events` | Đúng 1 `ROLE_CREATED`: `user_id` NULL, `actor_user_id`=người gọi, `SUCCESS`, metadata `roleId, roleCode, roleName, isSystem=false`; không token/secret |
| XC-22 | P0 | Trigger Postgres làm lỗi insert audit / insert role | Gọi | `500` đúng envelope, rollback: không role, không audit; sau bỏ trigger gọi lại `201` |
| XC-23 | P1 | — | Vượt rate limit | **Hoãn** (0036), ghi `N/A` |
| XC-24 | P1 | DB dừng | Gọi | `503` hoặc `500` (chấp nhận), envelope, không lộ nội bộ |
| XC-25 | P0 | Role vừa tạo | Xem `role_permissions` và `GET /roles` | Không có permission nào; role xuất hiện trong `GET /roles` (cần `role:read`) |
| XC-26 | P0 | — | Thời gian | `createdAt`/`updatedAt`/`timestamp` ISO-8601 UTC; `createdAt = updatedAt` |
| XC-27 | P0 | Thiếu `X-Client-Message-Id` | Gọi | `400 CLIENT_MESSAGE_ID_INVALID` trước 401 |
| XC-28 | P0 | 401/403 | Đếm truy vấn | Không đọc/ghi bảng roles khi chưa qua authorization; body sai cũng không ghi |
| XC-29 | P0 | ADMIN | `PUT/PATCH/DELETE /roles` | `405`, `Allow: GET, POST` (so theo tập), sau 401 → 403 |
| XC-30 | P1 | ADMIN | `Content-Type` không phải JSON | `415`/`400` theo quy ước chung, không tạo role |
| XC-31 | P0 | DB đã ở V6 có dữ liệu | Chạy V7 | Chỉ mục `uq_roles_code` (UPPER(code), không WHERE) có, `ux_roles_code` mất; V1–V6 checksum nguyên; dữ liệu nguyên; chạy lại không đổi; DB mới V1→V7 cùng kết quả |
| XC-32 | P0 | DB có hai code chỉ khác hoa/thường | Chạy V7 | Migration thất bại rõ ràng, không sửa dữ liệu (kiểm ở test migration) |
| XC-33 | P0 | — | `GET /roles` hồi quy | 0043 vẫn đạt: `GET` cần `role:read`; `/roles/{id}` vẫn chặn |
| XC-34 | P0 | ADMIN | Kiểu sai: `code:123`, `name:["x"]`, `description:{}` | `400 VALIDATION_ERROR`, không ép kiểu |
| XC-35 | P1 | — | Log + ArchUnit | Không lộ token/SQL/stack; `ModuleBoundaryTest` xanh |
| XC-36 | P2 | ADMIN | `name` hoặc `description` chứa NUL (U+0000) ở đầu/giữa/cuối, hoặc ký tự điều khiển C0/DEL | `400 VALIDATION_ERROR` đúng trường, không echo, không 500, log không ERROR/stack trace, không tạo role/audit; tab, xuống dòng, CR vẫn hợp lệ (từ QA-03) |
