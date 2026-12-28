# Test cases — API chi tiết user `GET /api/v1/users/{id}`

**Ticket:** [backlog/0039-identity-get-user-detail-api.md](../../backlog/0039-identity-get-user-detail-api.md) · **Source:** Owner (UD-01..17 = 17 tiêu chí của design mục 8) + BA (UD-18..) · **Date:** 2026-12-28

## Scope
Backend `java-api`, HTTP thật trên Postgres 16. Mọi request có `X-Client-Message-Id` hợp lệ trừ khi nêu khác. Hợp đồng: [design](../../decisions/design-get-detail-user.md) + [ADR 0025](../../decisions/0025-get-user-detail-api-contract.md).

## Test cases

| ID | Priority | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| UD-01 | P0 | ADMIN có `user:read`; user ACTIVE | `GET /users/{id}` | `200`, đủ 9 trường dữ liệu, `Cache-Control: no-store` |
| UD-02 | P0 | User LOCKED | Gọi API | `200`, `status: LOCKED` |
| UD-03 | P0 | User DISABLED | Gọi API | `200`, `status: DISABLED` |
| UD-04 | P0 | — | Không gửi Authorization | `401 MISSING_ACCESS_TOKEN` |
| UD-05 | P0 | — | Bearer rác | `401 INVALID_ACCESS_TOKEN` |
| UD-06 | P0 | Token hết hạn | Gọi API | `401 ACCESS_TOKEN_EXPIRED` |
| UD-07 | P0 | Token sai loại (refresh/khác) | Gọi API | `401 UNSUPPORTED_TOKEN_TYPE` |
| UD-08 | P0 | CUSTOMER (không `user:read`) | Gọi API với id có thật | `403 FORBIDDEN`, không lộ dữ liệu |
| UD-09 | P0 | ADMIN | `id=abc`, `id=123`, UUID thiếu ký tự | `400 INVALID_UUID` |
| UD-10 | P0 | ADMIN | UUID hợp lệ không tồn tại | `404 USER_NOT_FOUND` |
| UD-11 | P0 | User đã soft-delete | Gọi API | `404 USER_NOT_FOUND` |
| UD-12 | P0 | User có 2 role hiệu lực | Gọi API | `roles` đủ cả hai |
| UD-13 | P0 | User không có role hiệu lực | Gọi API | `roles: []` |
| UD-14 | P0 | User chưa từng đăng nhập | Gọi API | `lastLoginAt: null` |
| UD-15 | P0 | User chưa đổi mật khẩu | Gọi API | `passwordChangedAt: null` |
| UD-16 | P0 | — | Gọi API thành công | Body không chứa `password`, `hash`, `failed`, `locked`, `deleted`, `version`, token, phiên |
| UD-17 | P0 | — | Gọi các ca 200, 400, 401, 403, 404 | Đều có `Cache-Control` chứa `no-store` (trừ `CLIENT_MESSAGE_ID_INVALID`, xem ADR 0025 điểm 7) |
| UD-18 | P0 | CUSTOMER | `id=abc` và id không tồn tại | `403 FORBIDDEN` (403 trước 400/404, không dò được user) |
| UD-19 | P0 | Không token | `id=abc` | `401` (token trước UUID) |
| UD-20 | P0 | Role đã soft-delete / liên kết `user_roles` bị thu hồi | Gọi API | Role đó không xuất hiện trong `roles` |
| UD-21 | P1 | User có `updated_at` khác `created_at` | Gọi API | `updatedAt` khớp DB; thời gian ISO-8601 UTC |
| UD-22 | P1 | — | Thiếu `X-Client-Message-Id` | `400 CLIENT_MESSAGE_ID_INVALID` (trước 401) |
| UD-23 | P1 | — | `POST/PUT/DELETE /users/{id}` | Không phải `200`; không đổi dữ liệu (401/403/405 theo cấu hình hiện có, ghi lại) |
| UD-24 | P1 | — | `id` hoa/thường, có ngoặc, có khoảng trắng, `id=%00` | UUID hoa/thường hợp lệ `200`; còn lại `400 INVALID_UUID`; không `500` |
| UD-25 | P1 | Query thừa `?id=...` hoặc `?status=...` | Gọi API | Bỏ qua, chỉ dùng path; `200` |
| UD-26 | P1 | DB lỗi hạ tầng (giả lập ở repository) | Gọi API | `503 SERVICE_UNAVAILABLE` dạng bao; lỗi khác `500` |
| UD-27 | P1 | — | Quét log ứng dụng sau các ca | Không có token, `Authorization`, giá trị `id` sai trong thông điệp lỗi trả client |
| UD-28 | P1 | — | Chạy ArchUnit + `ModuleBoundaryTest` | Xanh; 0038 (`GET /users`) không bị hồi quy |
| UD-30 | P0 | ADMIN (`user:read`) | `POST/PUT/PATCH/DELETE /users/{id}` | `405 METHOD_NOT_ALLOWED` dạng bao, header `Allow: GET`, `Cache-Control: no-store`; dữ liệu không đổi |
| UD-31 | P0 | Không token / token rác / hết hạn | Method sai trên `/users/{id}` | `401` với mã token như cũ (không `405`, không `Allow`) |
| UD-32 | P0 | CUSTOMER (không `user:read`) | Method sai trên `/users/{id}` | `403 FORBIDDEN` (không `405`, không `Allow`) |
| UD-33 | P1 | ADMIN | Method sai + `id` sai định dạng (`POST /users/abc`) | `405` (không `INVALID_UUID`) |
| UD-34 | P1 | ADMIN | Mọi method trên `/users/{uuid}/roles`, `/users/x/y`, `/users/search/x` | `401`/`403`/`404`, không bao giờ `405` (không lộ route) |
| UD-35 | P0 | Như UD-30..32 | Method sai trên `/users` (0038) | ADMIN `405` + `Allow: GET`; CUSTOMER `403`; không token `401`; không tạo/sửa/xóa user |
| UD-36 | P1 | ADMIN | Trường hợp lạ `%00`, `;x=1`, `%0A`, `%252d`, `/` cuối | Giữ như cũ (Tomcat 400 HTML hoặc `401` bao); không đổi do bổ sung 405 |
| UD-29 | P0 | Token ADMIN cũ của user đã bị khóa | Gọi API | Hành vi như ADR 0024 (token còn hạn vẫn `200`); ghi nhận |
