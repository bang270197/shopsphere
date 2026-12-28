# Use cases — Identity: API danh sách user `GET /api/v1/users`

**Ticket:** [backlog/0038-identity-list-users-api.md](../../backlog/0038-identity-list-users-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-28

## Summary
ADMIN cần xem danh sách tài khoản: phân trang, tìm theo username/email, lọc theo trạng thái và vai trò. API chỉ đọc, trả dữ liệu cá nhân nên luôn `Cache-Control: no-store`. Quyền `user:read` kiểm bằng claim `perms` của access token (không tra DB mỗi request). Hợp đồng: [ADR 0024](../../decisions/0024-list-users-api-contract.md) (thắng khi mâu thuẫn với [design List Users](../../decisions/ShopSphere_List_Users_API_Design_v1.0.md)); test case: [test-cases.md](test-cases.md); thiết kế API: [api-design-java-api.md](api-design-java-api.md).

## Actors
- **ADMIN**: có `user:read` trong token; xem, tìm, lọc danh sách.
- **STAFF / CUSTOMER / token thiếu quyền**: gọi thử, phải nhận 403 và không lộ dữ liệu user.
- **Người chưa đăng nhập hoặc token hỏng**: 401 với mã token cụ thể.
- **Kẻ tấn công có token ADMIN bị đánh cắp**: kéo dữ liệu user không giới hạn tốc độ cho tới khi có rate limiting (ticket 0036); thử chèn SQL qua `keyword`/`sort` (bị chặn nhờ tham số hóa và thứ tự cố định).

## Use cases

### UC-1 — ADMIN xem trang danh sách
- **Actor:** ADMIN · **Preconditions:** access token hợp lệ có `user:read`, header `X-Client-Message-Id` hợp lệ · **Trigger:** mở màn hình quản lý user.
- **Main flow:** (1) `GET /api/v1/users` (mặc định `page=0`, `size=20`). (2) `CorrelationFilter` kiểm mã tương quan. (3) `BearerAuthenticationFilter` kiểm chữ ký/hạn/loại token và lấy `perms` làm authority. (4) `SecurityConfig` kiểm `user:read`. (5) Controller bind và validate tham số. (6) `UserListReader` chạy một truy vấn lọc có phân trang, rồi một truy vấn gộp lấy vai trò của cả trang. (7) `200 {items, pagination}` kèm `Cache-Control: no-store`.
- **Business rules:** chỉ user chưa xóa mềm; `roles` chỉ gồm vai trò còn hiệu lực và chưa xóa mềm (sắp theo mã); user không vai trò có `roles: []`; chưa đăng nhập bao giờ thì `lastLoginAt: null`; không có `password_hash`, bộ đếm sai, mốc khóa, mốc xóa hay audit.
- **Postconditions:** không ghi gì vào DB, không ghi sự kiện bảo mật.

### UC-2 — Tìm theo từ khóa
- **Main flow:** `keyword` được cắt khoảng trắng, so khớp "chứa" không phân biệt hoa/thường trên `username` hoặc `email`. `%`, `_`, `\` là ký tự thường. Rỗng sau khi cắt = không tìm. Tối đa 100 ký tự sau khi cắt; dài hơn → `400 VALIDATION_ERROR` (details nêu `keyword`).
- **Ví dụ:** `keyword=customer01`, `keyword=EXAMPLE.com`, `keyword=a_b` chỉ khớp `a_b`, không khớp `axb`; `keyword` 100 ký tự → 200, 101 ký tự → 400.

### UC-3 — Lọc theo trạng thái và vai trò
- **Main flow:** `status` ∈ `ACTIVE|LOCKED|DISABLED` lọc theo cột `users.status` (ADR 0024 điểm 3: user khóa tạm đã hết `locked_until` vẫn hiện `LOCKED` cho tới lần đăng nhập kế); `role` ∈ `ADMIN|STAFF|CUSTOMER` chỉ tính liên kết `user_roles` còn hiệu lực với vai trò chưa xóa mềm. Ba bộ lọc ghép bằng AND; `totalElements` tính sau khi lọc. User khớp `role=STAFF` vẫn trả **đủ** các vai trò của họ.
- **Alternative:** giá trị lạ, sai chữ hoa/thường (`active`, `staff`), `DELETED` → `400 VALIDATION_ERROR`; rỗng hoặc chỉ khoảng trắng = không lọc.

### UC-4 — Duyệt nhiều trang
- **Main flow:** `size` 1..100. Thứ tự cố định `createdAt DESC, id DESC` nên các trang không trùng và không sót ngay cả khi nhiều user cùng `createdAt`. Trang vượt cuối: `200` với `items: []`, `totalElements` đúng, `hasPrevious: true`. Không kết quả: `totalElements: 0`, `totalPages: 0`.
- **Alternative:** `page` âm, `page`/`size` không phải số nguyên thập phân, `size` ngoài 1..100 → `400 VALIDATION_ERROR` (`details` chỉ nêu tên trường). Tham số `sort`/`orderBy` của client bị bỏ qua.

### UC-5 — Không đủ quyền
- **Main flow:** token hợp lệ nhưng `perms` không có `user:read` (CUSTOMER, STAFF thiếu quyền, `perms` rỗng) → `403 FORBIDDEN` dạng bao, đến **trước** validation 400 nên không lộ gì về tham số; service không được gọi, không có dữ liệu user trong body.

### UC-6 — Xác thực thất bại
- Thiếu/sai lược đồ → `401 MISSING_ACCESS_TOKEN`; rác/sai chữ ký/bị sửa → `401 INVALID_ACCESS_TOKEN`; hết hạn → `401 ACCESS_TOKEN_EXPIRED`; refresh token dùng làm Bearer → `401 UNSUPPORTED_TOKEN_TYPE`. Thiếu `X-Client-Message-Id` → `400 CLIENT_MESSAGE_ID_INVALID` (trước cả 401).

### UC-7 — Hạ tầng lỗi
- DB tạm thời không khả dụng (không tạo được transaction, mất kết nối, timeout) → `503 SERVICE_UNAVAILABLE`; lỗi bất ngờ khác → `500 INTERNAL_SERVER_ERROR`. Không lộ chi tiết, không ghi từ khóa vào log.

```mermaid
flowchart TD
    A[GET /api/v1/users] --> B{X-Client-Message-Id hợp lệ?}
    B -- không --> E1[400 CLIENT_MESSAGE_ID_INVALID]
    B -- có --> C{Bearer token hợp lệ?}
    C -- thiếu --> E2[401 MISSING_ACCESS_TOKEN]
    C -- sai / hỏng --> E3[401 INVALID_ACCESS_TOKEN]
    C -- hết hạn --> E4[401 ACCESS_TOKEN_EXPIRED]
    C -- sai loại --> E5[401 UNSUPPORTED_TOKEN_TYPE]
    C -- hợp lệ --> D{perms có user:read?}
    D -- không --> E6[403 FORBIDDEN]
    D -- có --> F{page, size, status, role, keyword hợp lệ?}
    F -- không --> E7[400 VALIDATION_ERROR]
    F -- có --> G[Truy vấn lọc + phân trang]
    G -- DB tạm lỗi --> E8[503 SERVICE_UNAVAILABLE]
    G -- ok --> H[Truy vấn gộp vai trò của cả trang]
    H --> I[200 items + pagination, Cache-Control: no-store]
```

## Trạng thái và vòng đời
Không có thực thể mới và không đổi trạng thái nào: API chỉ đọc. `status` hiển thị là giá trị cột `users.status` (`ACTIVE`, `LOCKED`, `DISABLED`); vòng đời của chúng thuộc các ticket đăng nhập/quản trị.

## Rủi ro đã biết (ADR 0024 Consequences)
- Đổi quyền hoặc vô hiệu hóa một ADMIN chỉ có hiệu lực sau khi access token của họ hết hạn (tối đa 15 phút).
- `LOCKED` có thể hiện cho tài khoản thực tế đã hết hạn khóa.
- Chưa có giới hạn tần suất (`429` thuộc ticket 0036).
