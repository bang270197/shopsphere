# Test cases — API xóa role `DELETE /api/v1/roles/{id}`

**Ticket:** [backlog/0046-identity-delete-role-api.md](../../backlog/0046-identity-delete-role-api.md) · **Source:** Owner (design mục 12) + BA · **Date:** 2027-01-02

## Scope
Backend `java-api`, HTTP thật trên Postgres 16, mọi request có `X-Client-Message-Id` hợp lệ. Hợp đồng: [design](../../decisions/design-delete-role.md) + [ADR 0032](../../decisions/0032-delete-role-api-contract.md). "ADMIN" = token có `perms` gồm `role:manage`. "Custom role" = `is_system=false`, chưa xóa mềm. "Đang dùng" = có `user_roles` và `users` cùng `deleted_at IS NULL`.

| ID | Priority | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| XRD-01 | P0 | Custom role không user, có 2 permission | ADMIN DELETE | `200`; `data` đúng 3 khóa `{id, deleted:true, deletedAt}`; `no-store`; `deleted_at`, `updated_at` đặt; `version`+1; `deletedAt` khớp DB |
| XRD-02 | P0 | Như XRD-01 | Sau DELETE: `role_permissions` của role | Mọi dòng active có `deleted_at`; không dòng nào bị xóa vật lý; dòng đã xóa mềm từ trước giữ nguyên `deleted_at`; bảng `permissions` và permission của role khác không đổi |
| XRD-03 | P0 | Custom role không permission | DELETE | `200`, không lỗi |
| XRD-04 | P0 | — | STAFF; CUSTOMER; token chỉ có `role:read` | `403 FORBIDDEN`, 403 trước 400/404 (id rác, id lạ) |
| XRD-05 | P0 | — | Không token / hết hạn / xấu / sai loại | `401` đúng mã; không truy vấn DB |
| XRD-06 | P0 | ADMIN | `id=abc`, thiếu ký tự | `400 INVALID_UUID` (trước 404; thông điệp trung tính) |
| XRD-07 | P0 | Custom role | DELETE kèm body (`{}`, `{"a":1}`, `x`) | `400 INVALID_REQUEST`; role nguyên; không audit. Không body / `Content-Length: 0` → hợp lệ |
| XRD-08 | P0 | — | UUID hợp lệ không tồn tại | `404 ROLE_NOT_FOUND`; không audit |
| XRD-09 | P0 | Role đã xóa mềm | DELETE lần hai | `404 ROLE_NOT_FOUND` (cùng thông điệp với không tồn tại); không audit thêm; `version` không đổi |
| XRD-10 | P0 | System role ADMIN / STAFF / CUSTOMER | DELETE (kể cả khi không user nào giữ, hoặc sau khi dọn `user_roles`) | `403 SYSTEM_ROLE_DELETION_NOT_ALLOWED`; role, permission, audit nguyên |
| XRD-11 | P0 | Custom role, user ACTIVE giữ | DELETE | `409 ROLE_IN_USE`; role, `role_permissions`, `user_roles` nguyên; không audit |
| XRD-12 | P0 | User LOCKED giữ role; user DISABLED giữ role | DELETE | `409 ROLE_IN_USE` cho cả hai |
| XRD-13 | P0 | Chỉ user đã xóa mềm giữ role | DELETE | `200`; `user_roles` nguyên (không xóa vật lý, không sửa) |
| XRD-14 | P0 | Chỉ `user_roles` đã xóa mềm (user còn sống) | DELETE | `200` |
| XRD-15 | P0 | Custom role, một user sống + một user đã xóa mềm giữ | DELETE | `409 ROLE_IN_USE` |
| XRD-16 | P0 | DELETE bị `409 ROLE_IN_USE` | Kiểm user | Không user nào bị mất role |
| XRD-17 | P0 | Xóa thành công | Đọc `user_security_events` | Đúng 1 `ROLE_DELETED`: `user_id` NULL, `actor_user_id`=ADMIN, `SUCCESS`, metadata `roleId`, `roleCode`, `roleName`, `isSystem=false`, `deletedAt`, `clientMessageId`; không token/secret |
| XRD-18 | P0 | Xóa thất bại (404/403/409/400) | Đếm audit | Không thêm dòng `ROLE_DELETED` |
| XRD-19 | P0 | Role đã xóa | `GET /roles` (có `role:read`) | Không còn role đó; không lộ `deletedAt`/`version` |
| XRD-20 | P0 | Role đã xóa | `POST /roles` cùng `code` (đúng và khác hoa/thường) | `409 ROLE_CODE_ALREADY_EXISTS`; hàng cũ vẫn còn trong DB với `code` nguyên |
| XRD-21 | P0 | Role đã xóa | `PATCH /roles/{id}` | `404 ROLE_NOT_FOUND`; không có API khôi phục (`POST/PUT/PATCH /roles/{id}/restore` → 401/404/405; thực tế 401 do `denyAll` đoạn nhiều tầng) |
| XRD-22 | P0 | Custom role không user | 2–16 DELETE song song, nhiều vòng | Đúng một `200`, còn lại `404` (hoặc `409 ROLE_DELETE_CONFLICT` nếu hết thời gian chờ khóa, nhưng không `500`); đúng 1 audit; `version` tăng đúng 1 |
| XRD-23 | P0 | Custom role không user | DELETE đua PATCH (0045) nhiều vòng | Không `500`; PATCH trả `200` (rồi DELETE vẫn `200`) hoặc `409 ROLE_UPDATE_CONFLICT`/`404`; trạng thái cuối luôn là role đã xóa, không dòng `roles` nào bị PATCH ghi sau `deleted_at`; audit khớp số thao tác thành công |
| XRD-24 | P0 | Custom role không user | DELETE đua với mô phỏng gán (kết nối riêng: khóa role `FOR UPDATE`, kiểm `deleted_at`, chèn `user_roles`) nhiều vòng | Luôn nhất quán: hoặc gán xong trước → DELETE `409 ROLE_IN_USE`; hoặc DELETE xong trước → mô phỏng thấy role đã xóa và không chèn. Không bao giờ có `user_roles` active trỏ role đã xóa mềm |
| XRD-25 | P0 | Trigger Postgres làm lỗi insert audit | DELETE | `500` envelope; rollback: `deleted_at` NULL, `version` nguyên, `role_permissions` nguyên, không audit; bỏ trigger gọi lại `200` |
| XRD-26 | P0 | Trigger làm lỗi update `roles`, rồi update `role_permissions` | DELETE | Như XRD-25 (rollback toàn bộ từng trường hợp); không trả `200` |
| XRD-27 | P0 | — | `DELETE /roles` (không id), `GET/POST/PUT /roles/{id}` | Không id: `405 Allow: GET, POST`; có id: `405 Allow: PATCH, DELETE` (sau 401 → 403); `/roles/{id}/x` vẫn `denyAll` |
| XRD-28 | P0 | Thiếu / sai `X-Client-Message-Id` | Gọi | `400 CLIENT_MESSAGE_ID_INVALID` trước 401 |
| XRD-29 | P0 | 401/403/400 (id, body) | Đếm truy vấn | Chưa qua authorization: không đọc/ghi `roles`; 400 id/body không truy vấn `roles` |
| XRD-30 | P0 | DB đã ở V8 | Chạy app | Không có V9; checksum V1–V8 nguyên |
| XRD-31 | P0 | — | Hồi quy 0043–0045 (list, create, update role) và 0039–0042 (user) | Vẫn đạt; `GET/PATCH` `/roles/{id}` không đổi hành vi (ngoài `Allow` của 405) |
| XRD-32 | P0 | Role có user (nhiều) giữ rồi gỡ qua DB | Gỡ hết rồi DELETE | `200` (chỉ kiểm liên kết còn sống) |
| XRD-33 | P1 | DB dừng | Gọi | `503` hoặc `500` (chấp nhận), envelope, không lộ nội bộ |
| XRD-34 | P1 | — | Vượt rate limit | **Hoãn** (0036), `N/A` |
| XRD-35 | P1 | — | Log + ArchUnit | Không lộ token/SQL/stack; `ModuleBoundaryTest` xanh; không `DELETE FROM` vật lý trên `roles`/`role_permissions`/`user_roles` (ArchUnit/`UserHardDeleteRuleTest` mở rộng nếu phù hợp) |
