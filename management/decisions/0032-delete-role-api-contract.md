# ADR 0032: Hợp đồng API `DELETE /api/v1/roles/{id}` (xóa mềm custom role)

**Status:** Accepted
**Date:** 2027-01-02
**Owner:** Owner (bang270197)

## Context
Owner viết [design-delete-role.md](design-delete-role.md) v1.0 (Approved). Đối chiếu code và ADR 0013–0031: `ROLE_DELETED` cần kiểm đã có trong `SecurityEventType`; `roles.version` đã có từ V8 (ADR 0031) và ADR 0031 đã dặn API xóa mềm **phải tăng `version`**; `ROLE_NOT_FOUND` đã có; chưa có `ROLE_IN_USE`, `SYSTEM_ROLE_DELETION_NOT_ALLOWED`, `ROLE_DELETE_CONFLICT`; `user_roles`, `role_permissions` đều có `deleted_at` (V2); chỉ mục `UPPER(code)` của V7 đã phủ cả role xóa mềm (design 4.4 đã thỏa, không cần migration); `/api/v1/roles/{id}` hiện chỉ có `PATCH`. **Chưa có API gán role cho user**, nên nửa "Assign" của giao thức khóa chung (design 8.3) chưa thể triển khai. PM chốt mặc định theo tiền lệ; mâu thuẫn thì ADR 0032 thắng.

## Decision
Triển khai đúng design, cộng:
1. **Không migration mới.** Dùng `version` (V8) và chỉ mục `UPPER(code)` (V7) sẵn có; V1–V8 không sửa.
2. **Mã lỗi mới:** `ROLE_IN_USE` (409), `SYSTEM_ROLE_DELETION_NOT_ALLOWED` (403), `ROLE_DELETE_CONFLICT` (409). Thông điệp không echo giá trị. `ROLE_DELETE_CONFLICT` chỉ dùng cho lỗi đồng thời xác định được (không lấy được khóa/hết thời gian chờ khóa/deadlock/`ObjectOptimisticLockingFailureException`); lỗi DB khác vẫn là `500`/`503` như 0033–0045.
3. **Chỉ kiểm permission `role:manage`** (claim `perms`), không kiểm thêm role ADMIN (như ADR 0027–0031). STAFF/CUSTOMER bị 403 trước khi truy vấn role đích.
4. **Thứ tự:** `X-Client-Message-Id` (400) → 401 → 403 `FORBIDDEN` → `400 INVALID_UUID` → body (có bất kỳ byte nào trong body → `400 INVALID_REQUEST`, kể cả `{}`; không body và `Content-Length: 0` hợp lệ) → transaction: khóa role (`SELECT … FOR UPDATE` qua `PESSIMISTIC_WRITE`, lọc `deleted_at IS NULL`) → `404 ROLE_NOT_FOUND` → `403 SYSTEM_ROLE_DELETION_NOT_ALLOWED` → `409 ROLE_IN_USE` → xóa mềm. System role bị 403 kể cả khi không có user nào giữ.
5. **Kiểm "đang dùng"** đúng design 4.5: tồn tại `user_roles.deleted_at IS NULL` nối `users.deleted_at IS NULL` cho role đó, **không lọc theo trạng thái user** (ACTIVE/LOCKED/DISABLED đều chặn). Không tự thu hồi role khỏi user.
6. **Xóa mềm (một transaction):** `roles.deleted_at = now`, `updated_at = now`, **`version = version + 1`** (bắt buộc, để một `PATCH` đang chạy thất bại `409 ROLE_UPDATE_CONFLICT` thay vì ghi vào dòng đã xóa); `role_permissions` đang active của role → `deleted_at = now` (không xóa vật lý, không đụng bản ghi đã xóa mềm từ trước, không đụng `permissions`); `user_roles` giữ nguyên. Role không có permission vẫn xóa được. Không khôi phục, không Restore API.
7. **Audit `ROLE_DELETED`** trong cùng transaction: `user_id` NULL, `actor_user_id` = người gọi, `result=SUCCESS`, metadata `roleId`, `roleCode`, `roleName`, `isSystem=false`, `deletedAt`, kèm `clientMessageId` như các audit trước; không token/secret. Chỉ ghi khi xóa thành công (không ghi ở 404/403/409). Audit hỏng → rollback toàn bộ.
8. **Response:** `200` `data` = `{id, deleted: true, deletedAt}` (UTC ISO-8601), `Cache-Control: no-store`; không trả mã role, permission, `version`; không trả entity. `deletedAt` trùng `deleted_at` lưu trong DB.
9. **Đồng thời:** hai DELETE cùng role → bên sau lấy được khóa thấy role đã xóa mềm → `404 ROLE_NOT_FOUND`, không audit trùng. DELETE đua với `PATCH` (0045): kết quả hợp lệ chỉ là `200` (PATCH thắng rồi DELETE xóa tiếp, version tăng) hoặc `409 ROLE_UPDATE_CONFLICT`/`404` cho PATCH; không bao giờ ghi lên dòng đã xóa mềm. **Giao thức khóa chung:** khi làm API gán role cho user, nó **phải** khóa role bằng cùng `PESSIMISTIC_WRITE` và kiểm `deleted_at`/`is_assignable` trong transaction trước khi tạo `user_roles` (ghi vào `coding-conventions` và `CANDIDATES.md` như ràng buộc cho ticket đó); ticket 0046 chỉ làm nửa Delete và phải có test đua với một bản mô phỏng thao tác gán (chèn `user_roles` bằng kết nối riêng có khóa role) để chứng minh khóa có tác dụng.
10. **Role Code không tái dùng:** tạo role cùng `code` (không phân biệt hoa/thường) sau khi xóa → `409 ROLE_CODE_ALREADY_EXISTS` (test bắt buộc; không đổi chỉ mục).
11. **`SecurityConfig`:** `DELETE /api/v1/roles/*` cần `role:manage`; `/roles/{id}` với method khác `PATCH`/`DELETE`: 401 → 403 (cần `role:read`) → `405` với `Allow: PATCH, DELETE`; `/roles` giữ `Allow: GET, POST`; đoạn nhiều tầng vẫn `denyAll`. `GET /roles` không còn trả role đã xóa (kiểm bằng test).
12. **Hoãn `429`** (10/phút/user, 30/phút/IP) sang 0036 như ADR 0024–0031. `500` thay vì `503` khi DB dừng giữa transaction chấp nhận như 0033–0045.

## Consequences
- Xóa role là một chiều trong MVP; muốn role tương tự phải tạo role mới với mã khác.
- Muốn xóa role đang dùng, Admin phải gỡ role khỏi từng user trước (chưa có API gán/thu hồi, nên tới khi có thì role đã gán chỉ gỡ được qua DB).
- Nửa Assign của khóa chung chưa kiểm thử được bằng API thật; ràng buộc được ghi lại cho ticket gán role.
- Chưa giới hạn tần suất tới khi xong 0036.
