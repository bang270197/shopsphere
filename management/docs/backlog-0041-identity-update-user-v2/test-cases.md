# Test cases — API cập nhật user v2.0 `PATCH /api/v1/users/{id}`

**Ticket:** [backlog/0041-identity-update-user-api-v2.md](../../backlog/0041-identity-update-user-api-v2.md) · **Source:** BA (suy từ design v2.0 mục 11 và ADR 0027) · **Date:** 2026-12-29

## Scope
Chỉ các ca **mới hoặc thay đổi** so với [0040 `test-cases.md`](../backlog-0040-identity-update-user/test-cases.md) (UU-01..54). Mọi ca UU còn lại giữ nguyên (trừ chỗ nêu ở "Ca 0040 bị thay thế"); phần dữ liệu `data` của mọi ca 200 nay theo response gọn. Môi trường: HTTP thật trên Postgres 16; token ADMIN = `perms` có `user:update`, `sub` khác user đích.

## Test cases

| ID | Priority | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| UV-01 | P0 | User đích ACTIVE | ADMIN đổi `email` | `200`; `data` có đúng 6 khóa `id, username, email, status, updatedAt, revokedSessions`; `revokedSessions=0` |
| UV-02 | P0 | — | Quét response 200 | Không có `roles`, `createdAt`, `lastLoginAt`, `passwordChangedAt`, `password`, `hash`, `failed`, `locked`, `deleted`, `version`, token; `Cache-Control: no-store` |
| UV-03 | P0 | User ACTIVE có 3 refresh token ACTIVE | `status=LOCKED` | `200`, `revokedSessions=3`, 3 token đã thu hồi |
| UV-04 | P0 | User ACTIVE có 2 token ACTIVE và 1 token đã thu hồi/hết hạn trước | `status=DISABLED` | `revokedSessions` = số token ACTIVE thực chuyển (2) |
| UV-05 | P0 | User LOCKED, không còn token | `status=DISABLED` | `200`, `revokedSessions=0` |
| UV-06 | P0 | User ACTIVE có 3 token | Chỉ đổi `username`/`email` | `200`, `revokedSessions=0`, token còn nguyên |
| UV-07 | P0 | User LOCKED/DISABLED | `status=ACTIVE` | `200`, `revokedSessions=0` |
| UV-08 | P0 | Mọi giá trị chuẩn hóa = hiện tại | PATCH (gồm `status` cũ) | `200`, `updatedAt` giữ nguyên, `revokedSessions=0`, không sự kiện, token không bị thu hồi lại |
| UV-09 | P0 | Request đổi email + khóa, user có 2 token | PATCH | `200`, `revokedSessions=2`, `updatedAt` mới, đủ sự kiện |
| UV-10 | P0 | — | Body `{}` | `400 INVALID_REQUEST` (không còn `EMPTY_UPDATE_REQUEST`) |
| UV-11 | P0 | — | Không có body / body rỗng hoàn toàn | `400 INVALID_REQUEST` |
| UV-12 | P0 | — | Mã `EMPTY_UPDATE_REQUEST` | Không còn xuất hiện ở bất kỳ response nào (tìm trong mã nguồn và test) |
| UV-13 | P0 | ADMIN | `sub` = `{id}` + body sai (`{}`, `status:"FOO"`, `roles`) | `403 SELF_UPDATE_NOT_ALLOWED` (self trước validate body) |
| UV-14 | P0 | ADMIN | UUID hợp lệ không tồn tại + body sai | `404 USER_NOT_FOUND` (404 trước validate body) |
| UV-15 | P0 | User đã xóa mềm | PATCH + body sai | `404 USER_NOT_FOUND` |
| UV-16 | P0 | User đích khác ADMIN, tồn tại | Body sai (`{}`, `null`, `roles`, `email` sai, `status` sai) | `400` đúng mã (`INVALID_REQUEST`, `VALIDATION_ERROR`, `UNSUPPORTED_FIELD`); không đổi dữ liệu |
| UV-17 | P0 | CUSTOMER / chỉ `user:read` | PATCH + `id=abc` + body sai | `403 FORBIDDEN` (403 trước mọi thứ) |
| UV-18 | P0 | — | `id=abc` + body sai | `400 INVALID_UUID` (UUID trước 404/self/body) |
| UV-19 | P0 | Không token / token xấu | PATCH bất kỳ | `401` đúng mã |
| UV-20 | P1 | STAFF có `user:update` nhưng không có role ADMIN | PATCH hợp lệ | `200` (chỉ kiểm permission, ADR 0027 điểm 4) |
| UV-21 | P0 | 2 ADMIN, A khóa B | PATCH | `200`, `revokedSessions` = số token của B |
| UV-22 | P0 | ADMIN cuối | Khóa/vô hiệu bởi người có `user:update` khác | `409 LAST_ACTIVE_ADMIN_PROTECTED`, không thu hồi token, `revokedSessions` không xuất hiện (lỗi) |
| UV-23 | P0 | Hai request đồng thời khóa cùng một user có 3 token | Gửi song song | Một `revokedSessions=3`, request còn lại `revokedSessions=0` (đã LOCKED nên no-op): tổng 3, không thu hồi hai lần |
| UV-24 | P1 | — | Hồi quy đua ghi 0040 (cùng username; hai ADMIN khóa nhau) | Như UU-38, UU-40: luôn còn ≥ 1 ADMIN ACTIVE, không 500 |
| UV-25 | P1 | — | Rollback khi ghi sự kiện/thu hồi token lỗi | Như UU-41/42: dữ liệu nguyên vẹn, không `200` |
| UV-26 | P1 | — | `GET /users/{id}` sau PATCH | Vẫn trả User Detail đầy đủ (không đổi 0039), `updatedAt` khớp |
| UV-27 | P1 | — | Hồi quy 0038/0039: `GET /users`, `GET /users/{id}`, 405 cho POST/PUT/DELETE, thứ tự 401/403/405 | Xanh |
| UV-28 | P1 | — | Quét log + bảng `user_security_events` | Không có mật khẩu/token; email chỉ ở metadata audit |
| UV-29 | P1 | — | `X-Client-Message-Id` thiếu | `400 CLIENT_MESSAGE_ID_INVALID` trước 401 (không đổi) |

## Ca 0040 bị thay thế
- UU-15 (body `{}`/không body → `EMPTY_UPDATE_REQUEST`) → UV-10, UV-11 (`INVALID_REQUEST`).
- UU-07 (CUSTOMER + body hỏng → 403) giữ nguyên ý nghĩa, xem UV-17.
- UU-08 (self + body hợp lệ → 403) mở rộng: self + body sai → 403 (UV-13).
- Các ca 0040 kiểm `data` User Detail của PATCH (UU-01..03, UU-12, UU-19, UU-26..28, UU-51, UU-43) phải cập nhật sang response gọn (UV-01, UV-02).
