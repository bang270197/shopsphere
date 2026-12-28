# Test cases — API cập nhật user `PATCH /api/v1/users/{id}`

**Ticket:** [backlog/0040-identity-update-user-api.md](../../backlog/0040-identity-update-user-api.md) · **Source:** Owner (UU-01..38 suy từ mục 10 của design) + BA (UU-39..) · **Date:** 2026-12-28

## Scope
Backend `java-api`, HTTP thật trên Postgres 16. Mọi request có `X-Client-Message-Id` hợp lệ và `Content-Type: application/json` trừ khi nêu khác. Hợp đồng: [design](../../decisions/design-update-user.md) + [ADR 0026](../../decisions/0026-update-user-api-contract.md). "ADMIN" = token có `perms` gồm `user:update`, `sub` là một ADMIN khác user đích.

## Test cases

| ID | Priority | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| UU-01 | P0 | User đích CUSTOMER ACTIVE | ADMIN đổi `email` hợp lệ | `200` User Detail, email mới, `updatedAt` tăng, `Cache-Control: no-store`, ghi `EMAIL_CHANGED` |
| UU-02 | P0 | — | Đổi `username` hợp lệ | `200`, username mới, ghi `USERNAME_CHANGED` |
| UU-03 | P0 | — | Đổi cả ba trường cùng lúc | `200`, đủ thay đổi, mỗi thay đổi một sự kiện |
| UU-04 | P0 | — | Không gửi Authorization | `401 MISSING_ACCESS_TOKEN`, dữ liệu không đổi |
| UU-05 | P0 | — | Bearer rác / hết hạn / sai loại | `401` đúng mã (`INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE`) |
| UU-06 | P0 | Token chỉ có `user:read` hoặc CUSTOMER | PATCH bất kỳ | `403 FORBIDDEN`, dữ liệu không đổi, không lộ user có tồn tại |
| UU-07 | P0 | CUSTOMER | `id=abc` / id không tồn tại / body hỏng | `403 FORBIDDEN` (403 trước 400/404/body) |
| UU-08 | P0 | ADMIN | `sub` = `{id}`, body hợp lệ (cả chỉ đổi email) | `403 SELF_UPDATE_NOT_ALLOWED`, dữ liệu không đổi |
| UU-09 | P0 | ADMIN | `id=abc`, `id` thiếu ký tự | `400 INVALID_UUID` |
| UU-10 | P0 | ADMIN | UUID hợp lệ không tồn tại | `404 USER_NOT_FOUND` |
| UU-11 | P0 | User đích đã xóa mềm | Gọi API | `404 USER_NOT_FOUND`, không đổi gì |
| UU-12 | P0 | — | Chỉ gửi `email` | `200`, `username`, `status` giữ nguyên |
| UU-13 | P0 | — | `"email": null`, `"username": null`, `"status": null` | `400 VALIDATION_ERROR`, không đổi dữ liệu |
| UU-14 | P0 | — | `"email": ""`, `"email": "   "`, `"username": ""` | `400 VALIDATION_ERROR` |
| UU-15 | P0 | — | Body `{}` / không có body | `400 EMPTY_UPDATE_REQUEST` |
| UU-16 | P0 | — | Body `[]` / JSON hỏng / `status: 1` | `400 INVALID_REQUEST` (hoặc `VALIDATION_ERROR` cho kiểu sai; ghi lại thực tế theo ADR 0026 điểm 7) |
| UU-17 | P0 | — | Body có `roles`, `password`, `id`, `passwordHash`, `deletedAt`, `version`... (một mình hoặc kèm trường hợp lệ) | `400 UNSUPPORTED_FIELD`, **không** áp dụng trường hợp lệ đi kèm |
| UU-18 | P0 | — | `username` `abc` (3), 51 ký tự, `a b`, `a@b`, `tên_có_dấu` | `400 VALIDATION_ERROR`, `details` nêu `username`, không echo giá trị |
| UU-19 | P0 | — | Biên `username` 4 và 50 ký tự hợp lệ; có `_` `.`; trim khoảng trắng đầu/cuối | `200` |
| UU-20 | P0 | — | `email` sai định dạng, 256 ký tự; biên 255 | Sai → `400 VALIDATION_ERROR`; 255 hợp lệ → `200` |
| UU-21 | P0 | — | `status` `FOO`, `active`, `DELETED`, `deleted_at` | `400 VALIDATION_ERROR` / `UNSUPPORTED_FIELD`; không đổi |
| UU-22 | P0 | — | Một trường sai (`email` sai) kèm `username` hợp lệ | `400`, **không** đổi `username` (atomic) |
| UU-23 | P0 | User khác dùng username `Bob_01` | Đổi sang `bob_01` / `BOB_01` | `409 USERNAME_ALREADY_EXISTS`, không đổi |
| UU-24 | P0 | User khác dùng email `a@x.com` | Đổi sang `A@X.com` | `409 EMAIL_ALREADY_EXISTS`, không đổi |
| UU-25 | P0 | User **xóa mềm** có username/email đó | Đổi sang giá trị đó | `409` (không tái sử dụng) |
| UU-26 | P0 | Chính user đích có `Customer01` | Đổi thành `customer01` (khác cách viết) | `200` (loại trừ chính mình), ghi `USERNAME_CHANGED` |
| UU-27 | P0 | Giá trị chuẩn hóa = hiện tại (cả ba trường) | PATCH | `200`, User Detail hiện tại, `updatedAt` **không đổi**, không có sự kiện |
| UU-28 | P0 | Chỉ một trường đổi, các trường khác no-op | PATCH | Chỉ sự kiện cho trường đổi; `updatedAt` tăng |
| UU-29 | P0 | User ACTIVE có 3 refresh token ACTIVE | `status=LOCKED` | `200` `LOCKED`; cả 3 token bị thu hồi (refresh bằng token cũ bị từ chối); sự kiện `ACCOUNT_LOCKED` có `metadata.source=ADMIN_MANUAL` |
| UU-30 | P0 | Như trên | `status=DISABLED` | `200`; token bị thu hồi; `ACCOUNT_DISABLED` |
| UU-31 | P0 | User LOCKED do đăng nhập sai (`failed_login_attempts=5`, `locked_until` có giá trị) | `status=ACTIVE` | `200`; `failed_login_attempts=0`, `locked_until=NULL`; `ACCOUNT_ACTIVATED`; đăng nhập lại được |
| UU-32 | P0 | User DISABLED | `status=ACTIVE` | `200`, reset như UU-31 |
| UU-33 | P0 | User ACTIVE bị ADMIN khóa tay | Chờ quá 15 phút (đẩy đồng hồ/`locked_until` không đặt) rồi đăng nhập | Vẫn bị khóa (không tự mở): `locked_until` là `NULL` |
| UU-34 | P0 | User LOCKED | `status=DISABLED` | `200`; thu hồi token còn lại nếu có; `ACCOUNT_DISABLED` |
| UU-35 | P1 | User DISABLED | `status=LOCKED` | `200` `LOCKED`, `locked_until=NULL`; `ACCOUNT_LOCKED` (ADR 0026 điểm 5) |
| UU-36 | P0 | Chỉ có 1 ADMIN ACTIVE (đích), người gọi có `user:update` nhưng không phải ADMIN ACTIVE đủ điều kiện đếm (ví dụ STAFF có `user:update`) | `status=LOCKED` rồi `DISABLED` | `409 LAST_ACTIVE_ADMIN_PROTECTED`, không đổi, không thu hồi token |
| UU-37 | P0 | Có 2 ADMIN ACTIVE | ADMIN A khóa ADMIN B | `200` (còn A) |
| UU-38 | P0 | Hai ADMIN (A, B) là tất cả | **Đồng thời** A khóa B và B khóa A | Tối đa một thành công; luôn còn ≥ 1 ADMIN ACTIVE; kẻ còn lại `409` hoặc `403 SELF`... (kiểm bất biến sau cùng) |
| UU-39 | P0 | ADMIN cuối nhưng chỉ đổi `email`/`username` | PATCH | `200` (không giảm số ADMIN ACTIVE) |
| UU-40 | P0 | Hai request đồng thời đặt cùng username mới cho hai user khác nhau | Gửi song song | Một `200`, một `409 USERNAME_ALREADY_EXISTS`; không `500` |
| UU-41 | P0 | Ghi sự kiện bảo mật lỗi (giả lập) | PATCH đổi email + khóa | Rollback toàn bộ: user, token, sự kiện không đổi; không `200` |
| UU-42 | P0 | Thu hồi token lỗi (giả lập) | PATCH `status=LOCKED` | Rollback: trạng thái user không đổi |
| UU-43 | P0 | — | Quét response 200/lỗi | Không có `password`, `hash`, `failed`, `locked`, `deleted`, `version`, token, phiên; `Cache-Control: no-store` |
| UU-44 | P0 | — | Quét log và bản ghi `user_security_events` | Không có mật khẩu/token; email chỉ ở metadata audit, không ở log ứng dụng |
| UU-45 | P1 | — | Thiếu `X-Client-Message-Id` | `400 CLIENT_MESSAGE_ID_INVALID` (trước 401) |
| UU-46 | P1 | — | `Content-Type` khác JSON / thiếu | `415 UNSUPPORTED_MEDIA_TYPE` (hoặc theo cấu hình hiện có, ghi lại) |
| UU-47 | P1 | — | `PUT`/`POST`/`DELETE /users/{id}` | `405` (0039) với ADMIN; hồi quy; `GET /users/{id}` vẫn `200` với `user:read` |
| UU-48 | P1 | Token chỉ có `user:update`, không `user:read` | `GET /users/{id}` | `403`; PATCH vẫn chạy (quyền độc lập) |
| UU-49 | P1 | DB lỗi hạ tầng (giả lập ở repository) | PATCH | `503 SERVICE_UNAVAILABLE`; lỗi khác `500` |
| UU-50 | P1 | — | Chạy ArchUnit + `ModuleBoundaryTest` + hồi quy 0038/0039 | Xanh |
| UU-51 | P1 | User đích là ADMIN (không phải cuối) | Đổi `email`, `username` | `200`; `roles` vẫn đủ |
| UU-52 | P1 | Username mới có ký tự Unicode trông giống ASCII, hoặc dài dưới biên sau trim | Gửi | `400 VALIDATION_ERROR` |
| UU-53 | P1 | Token ADMIN cũ của user đích bị khóa | User bị khóa gọi API khác bằng token còn hạn | Hành vi như ADR 0024/0026 (còn hiệu lực tới `exp`); ghi nhận |
| UU-54 | P1 | User bị khóa có refresh token | `POST /auth/refresh` (nếu đã có) hoặc kiểm DB | Token đã `revoked`; không dùng được lại |
