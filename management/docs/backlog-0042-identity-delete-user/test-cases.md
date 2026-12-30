# Test cases — API xóa mềm user `DELETE /api/v1/users/{id}`

**Ticket:** [backlog/0042-identity-delete-user-api.md](../../backlog/0042-identity-delete-user-api.md) · **Source:** Owner (XD-01..16 = 16 tiêu chí của design mục 9) + BA (XD-17..) · **Date:** 2026-12-29

## Scope
Backend `java-api`, HTTP thật trên Postgres 16. Mọi request có `X-Client-Message-Id` hợp lệ. Hợp đồng: [design](../../decisions/design-delete-user.md) + [ADR 0028](../../decisions/0028-delete-user-api-contract.md). "ADMIN" = token có `perms` gồm `user:delete`, `sub` là một ADMIN khác user đích.

## Test cases

| ID | Priority | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| XD-01 | P0 | User ACTIVE | ADMIN `DELETE /users/{id}` | `200`; `data` đúng 4 khóa `id, deleted:true, deletedAt, revokedSessions`; `no-store`; DB `deleted_at`, `updated_at` đặt |
| XD-02 | P0 | User LOCKED | Gọi API | `200` |
| XD-03 | P0 | User DISABLED | Gọi API | `200` |
| XD-04 | P0 | User đã xóa mềm | Gọi API | `404 USER_NOT_FOUND`, không thêm sự kiện |
| XD-05 | P0 | ADMIN | `sub` = `{id}` | `403 SELF_DELETE_NOT_ALLOWED`, không đổi dữ liệu |
| XD-06 | P0 | Đích là ADMIN ACTIVE cuối cùng (người gọi là STAFF/user khác có `user:delete`) | Gọi API | `409 LAST_ACTIVE_ADMIN_PROTECTED`, không đổi, không thu hồi token |
| XD-07 | P0 | — | Sau XD-01 xem DB | `deleted_at`/`updated_at` đúng thời điểm, bằng `data.deletedAt` |
| XD-08 | P0 | User có 3 refresh token ACTIVE + 1 đã thu hồi | Gọi API | `revokedSessions=3`, mọi token ACTIVE → thu hồi |
| XD-09 | P0 | User không có token | Gọi API | `revokedSessions=0` |
| XD-10 | P0 | User có 2 vai trò | Gọi API | `user_roles` giữ nguyên số bản ghi, vai trò không đổi |
| XD-11 | P0 | — | Xem `user_security_events` | Đúng 1 sự kiện `ACCOUNT_DELETED`: `user_id`=đích, `actor_user_id`=người gọi, `result=SUCCESS`, metadata `source=ADMIN_MANUAL`, `oldStatus`, `deletedAt` |
| XD-12 | P0 | — | Quét DB | Không có DELETE vật lý: bản ghi `users` còn nguyên (`deleted_at` đặt) |
| XD-13 | P0 | Giả lập lỗi ghi sự kiện / thu hồi token (trigger Postgres) | Gọi API | Rollback toàn bộ: `deleted_at` NULL, token nguyên, 0 sự kiện, không `200` |
| XD-14 | P0 | — | Hai request xóa cùng user đồng thời (nhiều vòng) | Một `200`, một `404`; đúng 1 sự kiện; `revokedSessions` tổng đúng |
| XD-15 | P0 | User đã xóa | `GET /users`, `GET /users/{id}`, `PATCH /users/{id}` | Không có trong danh sách; `404`; `404` |
| XD-16 | P0 | User đã xóa | Đăng nhập; dùng lại refresh token cũ | Đăng nhập bị từ chối như user không tồn tại; token đã thu hồi |
| XD-17 | P0 | — | Không token / token xấu/hết hạn/sai loại | `401` đúng mã (`MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE`); không đổi dữ liệu |
| XD-18 | P0 | CUSTOMER / chỉ `user:read`/`user:update` | Gọi API (id thật, id lạ, `abc`) | `403 FORBIDDEN` cho cả ba (403 trước 400/404) |
| XD-19 | P0 | ADMIN | `id=abc`, thiếu ký tự | `400 INVALID_UUID` |
| XD-20 | P0 | ADMIN | UUID hợp lệ không tồn tại | `404 USER_NOT_FOUND` |
| XD-21 | P0 | ADMIN | `sub`=`{id}` đồng thời id đã xóa mềm | `404` (404 trước self) |
| XD-22 | P0 | Username/email của user đã xóa | `register` hoặc `PATCH` user khác sang giá trị đó | `409 USERNAME_ALREADY_EXISTS` / `EMAIL_ALREADY_EXISTS` |
| XD-23 | P0 | 2 ADMIN (A, B là tất cả) | **Đồng thời** A xóa B và B xóa A (nhiều vòng) | Tối đa một thành công; luôn còn ≥ 1 ADMIN ACTIVE; kẻ còn lại `409`/`404`; không `500` |
| XD-24 | P0 | 2 ADMIN | A xóa B (còn A) | `200` |
| XD-25 | P0 | ADMIN cuối + PATCH khóa đồng thời với DELETE do hai người khác nhau | Gửi song song | Bất biến giữ: luôn còn ≥ 1 ADMIN ACTIVE |
| XD-26 | P0 | Đích là ADMIN LOCKED/DISABLED (không còn ACTIVE) | Gọi API | `200` (không giảm số ADMIN ACTIVE) |
| XD-27 | P0 | DB đã ở V4 có user/role/token | Chạy Flyway lên V5 | Thành công; dữ liệu cũ nguyên; quyền `user:delete` tồn tại, cấp cho ADMIN (13 quyền), không cấp cho STAFF/CUSTOMER; V1–V4 không đổi (checksum) |
| XD-28 | P0 | DB mới | Flyway V1→V5 | Thành công; seed đủ 13 quyền cho ADMIN |
| XD-29 | P0 | ADMIN đăng nhập sau V5 | Xem `perms` trong JWT | Có `user:delete` |
| XD-30 | P1 | — | Gửi kèm body (`{"reason":"x","userId":"..."}`) | Bỏ qua body, `200` như không body, không echo, không dùng `reason` |
| XD-31 | P1 | — | Response 200 + lỗi | Không có username, email, mật khẩu, hash, token; lỗi có `no-store` (trừ `CLIENT_MESSAGE_ID_INVALID`) |
| XD-32 | P1 | — | Thiếu `X-Client-Message-Id` | `400 CLIENT_MESSAGE_ID_INVALID` (trước 401) |
| XD-33 | P1 | — | `POST`/`PUT` `/users/{id}`; `DELETE /users` | `POST`/`PUT` → 405 `Allow` chứa `GET, PATCH, DELETE` (so theo tập); `DELETE /users` → 405 `Allow: GET`; thứ tự 401 → 403 → 405 |
| XD-34 | P1 | DB lỗi hạ tầng (giả lập ở repository) | Gọi API | `503 SERVICE_UNAVAILABLE` dạng bao |
| XD-35 | P1 | — | Quét log và `user_security_events` | Không token/mật khẩu; email không có trong log và metadata của sự kiện xóa |
| XD-36 | P1 | — | ArchUnit, `ModuleBoundaryTest`, `UserHardDeleteRuleTest` + hồi quy 0038–0041 | Xanh |
| XD-37 | P1 | Token ADMIN của user bị xóa còn hạn | Gọi API khác bằng token đó | Còn hiệu lực tới `exp` (ADR 0028 hệ quả); ghi nhận |
| XD-38 | P1 | Lost update: PATCH đổi email cùng lúc với DELETE cùng user | Song song nhiều vòng | Không `500`; kết quả nhất quán (DELETE thắng hoặc PATCH `404`/no-op) và đúng 1 sự kiện xóa |
