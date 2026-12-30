# Use cases — API danh sách role `GET /api/v1/roles`

**Ticket:** [backlog/0043-identity-list-roles-api.md](../../backlog/0043-identity-list-roles-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-30

## Summary
ADMIN xem toàn bộ vai trò (hệ thống và tùy chỉnh) chưa bị xóa mềm để quản lý và để chọn role khi gán cho user. API chỉ trả thông tin cơ bản của role (không kèm quyền), không phân trang, không lọc. Hợp đồng: [design-list-role.md](../../decisions/design-list-role.md) và [ADR 0029](../../decisions/0029-list-roles-api-contract.md) (thắng khi mâu thuẫn).

## Actors
- **ADMIN:** người dùng có quyền `role:read` trong claim `perms` của access token (migration V6 cấp cho role `ADMIN`).
- **STAFF / CUSTOMER / người có token thiếu `role:read`:** bị từ chối 403.
- **Client chưa đăng nhập:** bị từ chối 401.

## Use cases

### UC-1 — Xem danh sách role
- **Actor:** ADMIN · **Preconditions:** access token Bearer hợp lệ có `role:read`; header `X-Client-Message-Id` hợp lệ · **Trigger:** `GET /api/v1/roles`.
- **Main flow:** 1. Bộ lọc tương quan kiểm `X-Client-Message-Id`. 2. Bộ xác thực Bearer kiểm token và đặt `perms` làm authority. 3. `SecurityConfig` kiểm `role:read`. 4. `RoleController` đặt `userId` vào MDC, gọi `RoleListService`. 5. Reader đọc một truy vấn chỉ-đọc, mapper đổi sang `RoleResponse`. 6. Trả `200` `data` là mảng, `Cache-Control: no-store`.
- **Alternative / error flows:** header thiếu/sai → 400 `CLIENT_MESSAGE_ID_INVALID`; không token / token sai / hết hạn / sai loại → 401 (4 mã); thiếu `role:read` → 403 `FORBIDDEN`; method khác GET → 405 `Allow: GET` (sau 401, 403); DB tạm thời không khả dụng → 503, lỗi khác → 500.
- **Postconditions:** không đổi dữ liệu, không ghi sự kiện bảo mật.
- **Business rules:** chỉ role `deleted_at IS NULL`; sắp xếp cố định `created_at ASC, code ASC`; không có role nào → `200` `data: []` (không 404); `isAssignable` trả đúng giá trị DB (seed `ADMIN` là `true`); query string bị bỏ qua; không trả quyền, `deletedAt`, version.

```mermaid
flowchart TD
  A[GET /api/v1/roles] --> B{X-Client-Message-Id hợp lệ?}
  B -- không --> E400[400 CLIENT_MESSAGE_ID_INVALID]
  B -- có --> C{Bearer token hợp lệ?}
  C -- không --> E401[401 MISSING / INVALID / EXPIRED / UNSUPPORTED]
  C -- có --> D{perms có role:read?}
  D -- không --> E403[403 FORBIDDEN]
  D -- có --> M{method = GET?}
  M -- không --> E405[405 METHOD_NOT_ALLOWED, Allow: GET]
  M -- có --> Q[Một truy vấn đọc roles chưa xóa mềm]
  Q -- DB lỗi --> E5[503 / 500]
  Q --> R[200 data: mảng RoleResponse, có thể rỗng]
```

### UC-2 — Role STAFF/CUSTOMER cố xem danh sách
- **Actor:** STAFF/CUSTOMER · **Main flow:** token không có `role:read` → 403 `FORBIDDEN` trước khi truy vấn DB; không lộ dữ liệu role.

## Non-functional notes
Một truy vấn duy nhất, tám cột, không JOIN quyền, không N+1. Quyền theo claim nên đổi quyền chỉ có hiệu lực khi token cũ hết hạn (tối đa 15 phút); token ADMIN cấp trước V6 nhận 403 tới khi đăng nhập lại. Log chỉ ghi `userId` và số lượng role, không ghi dữ liệu role hay token.

## Assumptions & open questions
- Assumption: theo ADR 0029, chỉ kiểm permission `role:read`, không kiểm thêm role ADMIN.
- Open (xem tài liệu API): `test-cases.md` XR-01 ghi thứ tự "CUSTOMER/STAFF/ADMIN"; ba role seed cùng `created_at` nên thứ tự thực tế là `ADMIN, CUSTOMER, STAFF` (theo `code ASC`); test khẳng định thứ tự thực tế.
- Open: seed `ADMIN.is_assignable = true` (design ví dụ `false`); đổi seed thuộc ticket gán role.

## Out of scope
429 (0036); tạo/sửa/xóa role, gán role, xem permission của role, phân trang/lọc, frontend, sửa seed V2.

## Related
[api-design-java-api.md](api-design-java-api.md) · [test-cases.md](test-cases.md) · [ADR 0029](../../decisions/0029-list-roles-api-contract.md)
