# Test cases — API danh sách user `GET /api/v1/users`

**Ticket:** [backlog/0038-identity-list-users-api.md](../../backlog/0038-identity-list-users-api.md) · **Source:** Owner (UL-01..24 = 24 tiêu chí của design mục 7, giữ nguyên nội dung) + BA (UL-25..) · **Date:** 2026-12-28

## Scope
Backend `java-api`, HTTP thật trên Postgres 16. Mọi request có `X-Client-Message-Id` hợp lệ trừ khi nêu khác. Hợp đồng: design + [ADR 0024](../../decisions/0024-list-users-api-contract.md).

## Test cases

| ID | Priority | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| UL-01 | P0 | ADMIN có `user:read` | `GET /users` | `200`, `data.items` + `data.pagination` |
| UL-02 | P0 | — | Không gửi Authorization | `401 MISSING_ACCESS_TOKEN` |
| UL-03 | P0 | — | Bearer rác | `401 INVALID_ACCESS_TOKEN` |
| UL-04 | P0 | Token hết hạn | Gọi API | `401 ACCESS_TOKEN_EXPIRED` |
| UL-05 | P0 | User CUSTOMER (không `user:read`) | Gọi API | `403 FORBIDDEN`, không lộ dữ liệu user |
| UL-06 | P0 | — | Không truyền query | `page=0`, `size=20` |
| UL-07 | P0 | — | `page=-1`, `page=abc`, `page=1.5` | `400 VALIDATION_ERROR` |
| UL-08 | P0 | — | `size=0`, `size=101`, `size=abc` | `400 VALIDATION_ERROR` |
| UL-09 | P0 | User `customer01` | `keyword=customer01` | User xuất hiện |
| UL-10 | P0 | User có email `customer01@example.com` | `keyword=example.com` | User xuất hiện |
| UL-11 | P1 | như trên | `keyword=CUSTOMER01`, `keyword=Customer01` | Không phân biệt hoa/thường |
| UL-12 | P0 | Có ACTIVE, LOCKED, DISABLED | `status=LOCKED` | Chỉ trả user có `status` đó |
| UL-13 | P0 | — | `status=FOO`, `status=active`, `status=DELETED` | `400 VALIDATION_ERROR` |
| UL-14 | P0 | Có ADMIN, STAFF, CUSTOMER | `role=STAFF` | Chỉ trả user có role đó |
| UL-15 | P0 | — | `role=FOO`, `role=staff` | `400 VALIDATION_ERROR` |
| UL-16 | P0 | User soft-deleted | Liệt kê | Không xuất hiện (cả khi khớp keyword) |
| UL-17 | P0 | User có 2 role | Liệt kê | `roles` đủ cả hai |
| UL-18 | P0 | User không có role | Liệt kê | `roles: []` |
| UL-19 | P0 | User chưa từng đăng nhập | Liệt kê | `lastLoginAt: null` |
| UL-20 | P0 | — | `keyword` không khớp ai | `items: []`, `totalElements: 0`, `totalPages: 0` |
| UL-21 | P0 | 3 user | `page=99` | `200`, `items: []`, `totalElements` đúng |
| UL-22 | P0 | Nhiều user cùng `createdAt` | Liệt kê | Thứ tự phụ `id DESC`, ổn định giữa các trang |
| UL-23 | P0 | — | Kiểm body | Không có `password_hash`, `failed_login_attempts`, `locked_until`, `deleted_at`, audit |
| UL-24 | P0 | — | Kiểm header | `Cache-Control: no-store` (cả 200 và lỗi 4xx của API này) |
| UL-25 | P0 | — | Không gửi `X-Client-Message-Id` | `400 CLIENT_MESSAGE_ID_INVALID` (trước 401) |
| UL-26 | P1 | User `a_b` và `axb` | `keyword=a_b`, `keyword=%` | `_` và `%` được coi là ký tự thường: chỉ `a_b` khớp; `%` không khớp tất cả |
| UL-27 | P1 | — | `keyword=%20customer01%20` | Trim, ra cùng kết quả như không có khoảng trắng |
| UL-28 | P0 | Role đã soft-delete hoặc liên kết `user_roles` đã xóa/hết hiệu lực | Liệt kê | Role đó không có trong `roles`; `role=` role đó không khớp user |
| UL-29 | P1 | Lọc đồng thời | `keyword`+`status`+`role` | Điều kiện AND; `totalElements`/`totalPages`/`hasNext`/`hasPrevious` đúng sau lọc |
| UL-30 | P1 | 45 user | `size=20`: trang 0, 1, 2 | `totalPages=3`; `hasNext`/`hasPrevious` đúng ở từng trang; không trùng/lọt user giữa các trang |
| UL-31 | P1 | Hai tham số `sort`/`orderBy` từ client | `?sort=password_hash` | Bỏ qua, không lỗi SQL, thứ tự vẫn mặc định |
| UL-32 | P1 | DB tạm dừng | Gọi API | `503 SERVICE_UNAVAILABLE` (nếu hạ tầng lỗi chung cho phép; ghi nhận nếu là lỗi kế thừa như 0033) |
| UL-33 | P1 | Token ADMIN hợp lệ | Quét log | Không có access token/Authorization trong log |
| UL-34 | P1 | User LOCKED có `locked_until` đã hết hạn | `status=LOCKED` | Vẫn xuất hiện (lọc theo cột DB, ADR 0024 điểm 3) |
| UL-35 | P0 | — | `keyword` đúng 100 ký tự; 100 ký tự có khoảng trắng bao quanh | `200` (đếm sau trim) |
| UL-36 | P0 | — | `keyword` 101 ký tự; 101 ký tự có khoảng trắng bao quanh | `400 VALIDATION_ERROR`, `details` có `keyword`, không echo giá trị |
| UL-37 | P1 | — | `keyword` 100000 ký tự | Tomcat từ chối (HTML) — giới hạn container, chỉ ghi nhận, không phải lỗi của API |
| UL-38 | P1 | — | `status=`, `role=`, `keyword=` rỗng hoặc chỉ khoảng trắng | `200`, không lọc (Owner giữ nguyên) |

Priority: P0 phải qua · P1 nên qua. UL-32 phụ thuộc cách xử lý lỗi DB chung (kế thừa).

## Test data
Dữ liệu giả, tạo bằng test; không dùng tài khoản thật. Token ADMIN lấy bằng login thật hoặc phát hành qua `JwtTokenService` trong test; token thiếu quyền dùng user CUSTOMER.

## Out of scope
`429` (ticket 0036), `GET /users/{id}` và các API quản lý user khác, sắp xếp do client chọn, frontend, đổi quyền/khóa user.
