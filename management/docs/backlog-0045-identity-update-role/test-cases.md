# Test cases — API sửa role `PATCH /api/v1/roles/{id}`

**Ticket:** [backlog/0045-identity-update-role-api.md](../../backlog/0045-identity-update-role-api.md) · **Source:** Owner (design mục 11) + BA · **Date:** 2026-12-31

## Scope
Backend `java-api`, HTTP thật trên Postgres 16, mọi request có `X-Client-Message-Id` hợp lệ. Hợp đồng: [design](../../decisions/design-update-role.md) + [ADR 0031](../../decisions/0031-update-role-api-contract.md). "ADMIN" = token có `perms` gồm `role:manage`. "Custom role" = `is_system=false`, chưa xóa mềm.

| ID | Priority | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| XRU-01 | P0 | Custom role | ADMIN PATCH `{name,description,isAssignable}` | `200`; `data` đúng 8 khóa; giá trị mới; `code`, `isSystem`, `createdAt` không đổi; `updatedAt` mới; `no-store`; `version`+1 |
| XRU-02 | P0 | Custom role | Chỉ gửi `name` (rồi chỉ `description`, rồi chỉ `isAssignable`) | Chỉ trường đó đổi, các trường khác nguyên |
| XRU-03 | P0 | — | Token có `role:read` nhưng không `role:manage`; STAFF; CUSTOMER | `403 FORBIDDEN`, 403 trước 400/404 (id rác, id lạ) |
| XRU-04 | P0 | — | Không token / hết hạn / xấu / sai loại | `401` đúng mã |
| XRU-05 | P0 | ADMIN | `id=abc`, thiếu ký tự | `400 INVALID_UUID` (trước cả body sai) |
| XRU-06 | P0 | ADMIN | UUID hợp lệ không tồn tại / đã xóa mềm, body hợp lệ | `404 ROLE_NOT_FOUND` |
| XRU-07 | P0 | System role ADMIN/STAFF/CUSTOMER | PATCH body hợp lệ | `403 SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED`, không đổi dữ liệu/audit |
| XRU-08 | P0 | Custom role | Không body / JSON hỏng / không phải object / khóa trùng / `{}` | `400 INVALID_REQUEST` |
| XRU-09 | P0 | Custom role | Trường lạ: `code`, `id`, `isSystem`, `permissions`, `createdAt`, `updatedAt`, `deletedAt`, trường bất kỳ | `400 UNSUPPORTED_FIELD`, kể cả khi kèm giá trị sai ở trường hợp lệ; không đổi dữ liệu |
| XRU-10 | P0 | Custom role | `name:null`, `""`, toàn khoảng trắng, 101 ký tự, kiểu sai (số/mảng/object/bool) | `400 VALIDATION_ERROR`; 100 ký tự → `200` |
| XRU-11 | P0 | Custom role có mô tả | `description:null` | `200`, mô tả thành `null`; `""`/khoảng trắng cũng thành `null` |
| XRU-12 | P0 | Custom role | `description` 256 ký tự / kiểu sai | `400`; 255 → `200` |
| XRU-13 | P0 | Custom role | `isAssignable:null`, `"true"`, `1` | `400 VALIDATION_ERROR` (không ép kiểu) |
| XRU-14 | P0 | Custom role | `name` có NUL / C0 / DEL (đầu, giữa, cuối); `description` tương tự | `400 VALIDATION_ERROR`, không 500, log không ERROR; tab/LF/CR hợp lệ |
| XRU-15 | P0 | Custom role | Trim `name`/`description`, giữ khoảng trắng giữa | Lưu đúng chuẩn hóa |
| XRU-16 | P0 | Custom role | Gửi đúng giá trị hiện tại (mọi trường; sau chuẩn hóa) | `200` role hiện tại; `updated_at`, `version` không đổi; 0 sự kiện mới |
| XRU-17 | P0 | Custom role | Đổi `name` + `isAssignable` | Đúng 1 `ROLE_UPDATED`: `actor_user_id`=ADMIN, `SUCCESS`, metadata `changes` chỉ gồm 2 trường với `oldValue/newValue`; không token/secret |
| XRU-18 | P0 | Custom role, user đang giữ role | `isAssignable` true→false | `user_roles` giữ nguyên; role không tự bị thu hồi; false→true cũng không tự gán |
| XRU-19 | P0 | — | Hai PATCH đồng thời (2–16, nhiều vòng) cùng role | Không `500`; mỗi `200` tương ứng một thay đổi thật; phần còn lại `409 ROLE_UPDATE_CONFLICT` hoặc `200`; trạng thái cuối khớp một request thắng/chuỗi hợp lệ; số audit = số `200` có đổi; không mất cập nhật |
| XRU-20 | P0 | Trigger Postgres làm lỗi insert audit / update roles | PATCH có thay đổi | `500` envelope; rollback: role nguyên, không audit, `version` nguyên; bỏ trigger gọi lại `200` |
| XRU-21 | P0 | Role xóa mềm giữa chừng | PATCH đang chạy | Không 500; `404` hoặc `409` |
| XRU-22 | P0 | — | `PATCH /roles` (không id), `POST/PUT/DELETE/GET /roles/{id}` | Không id: `405 Allow: GET, POST`; có id: `405 Allow: PATCH` (sau 401 → 403) |
| XRU-23 | P0 | Thiếu `X-Client-Message-Id` | Gọi | `400 CLIENT_MESSAGE_ID_INVALID` trước 401 |
| XRU-24 | P0 | 401/403/400 (id, body) | Đếm truy vấn | Không đọc/ghi bảng roles khi chưa qua authorization; 400 id/body không truy vấn roles |
| XRU-25 | P0 | — | `GET /roles` sau PATCH | Phản ánh giá trị mới; không lộ `version`/`deletedAt` ở bất kỳ response |
| XRU-26 | P0 | DB đã ở V7 có dữ liệu | Chạy V8 | Cột `version` `NOT NULL DEFAULT 0`, mọi dòng = 0; V1–V7 checksum nguyên; chạy lại không đổi; DB mới V1→V8 cùng kết quả |
| XRU-27 | P0 | — | `PATCH /users/abc` | `400 INVALID_UUID` với thông điệp trung tính mới; hồi quy 0039–0042 (user) vẫn đạt |
| XRU-28 | P1 | — | Vượt rate limit | **Hoãn** (0036), `N/A` |
| XRU-29 | P1 | DB dừng | Gọi | `503` hoặc `500` (chấp nhận), envelope, không lộ nội bộ |
| XRU-30 | P0 | Custom role vừa tạo qua `POST` | Tạo → sửa → liệt kê | Luồng đầy đủ; `Location` của 0044 vẫn đúng |
| XRU-31 | P1 | — | Log + ArchUnit | Không lộ token/SQL/stack; `ModuleBoundaryTest` xanh |
