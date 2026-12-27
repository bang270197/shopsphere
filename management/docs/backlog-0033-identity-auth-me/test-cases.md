# Test cases — backlog 0033 (`GET /api/v1/auth/me`)

Nguồn: [design-auth-me.md](../../decisions/design-auth-me.md) mục 10, [ADR 0021](../../decisions/0021-auth-me-api-contract.md). Mọi request qua HTTP thật có `X-Client-Message-Id`.

| TC | Tình huống | Kết quả mong đợi |
|---|---|---|
| ME-01 | User ACTIVE, 1 vai trò, JWT hợp lệ | 200; `id, username, email, status=ACTIVE, roles, createdAt, lastLoginAt`; `Cache-Control: no-store`; `timestamp` UTC ISO-8601 |
| ME-02 | Thiếu Authorization / không phải Bearer | 401 `MISSING_ACCESS_TOKEN` |
| ME-03 | Sai chữ ký; payload bị sửa; `alg:none`; chuỗi rác | 401 `INVALID_ACCESS_TOKEN` |
| ME-04 | JWT hết hạn (đồng hồ cố định) | 401 `ACCESS_TOKEN_EXPIRED` |
| ME-05 | Sai `iss`; sai `aud` | 401 `INVALID_ACCESS_TOKEN` |
| ME-06 | Thiếu `sub`; `sub` không phải UUID | 401 `INVALID_ACCESS_TOKEN` |
| ME-07 | Refresh token (chuỗi đục) hoặc JWT không phải access token trong Bearer | 401 `UNSUPPORTED_TOKEN_TYPE` |
| ME-08 | JWT hợp lệ, user không tồn tại | 401 `INVALID_ACCESS_TOKEN` (không phải 404) |
| ME-09 | User LOCKED (khóa tay) | 403 `ACCOUNT_NOT_ACTIVE` |
| ME-10 | User DISABLED | 403 `ACCOUNT_NOT_ACTIVE` |
| ME-11 | User đã xóa mềm (mọi status) | 403 `ACCOUNT_NOT_ACTIVE` |
| ME-12 | User bị khóa do đăng nhập sai 5 lần (status LOCKED + `locked_until`), còn access token hợp lệ | 403 `ACCOUNT_NOT_ACTIVE` (ADR 0021 mục Điều chỉnh; ban đầu ghi nhầm là 200, sửa 2026-12-25) |
| ME-13 | ADMIN gán thêm vai trò rồi user gọi lại `/me` bằng cùng JWT cũ | `roles` có vai trò mới; claim `roles` của JWT bị bỏ qua |
| ME-14 | Vai trò bị thu hồi (`user_roles.deleted_at`) hoặc vai trò đã xóa mềm | không xuất hiện trong `roles` |
| ME-15 | User không có vai trò | `roles: []` |
| ME-16 | Nhiều vai trò | `roles` sắp xếp theo `code` |
| ME-17 | Chưa từng đăng nhập (`last_login_at` NULL) | `lastLoginAt: null` |
| ME-18 | Sau login thật | `lastLoginAt` khác null, khớp DB |
| ME-19 | Quét response | không có `password_hash`, `failed_login_attempts`, `locked_until`, `deleted_at`, `version`, `permissions`, token |
| ME-20 | Gửi `?userId=` khác, header/body chứa userId khác | bị bỏ qua; vẫn trả user của `sub` |
| ME-21 | Lỗi DB tạm thời / lỗi khác | 503 / 500, bao lỗi thống nhất, không lộ chi tiết |
| ME-22 | Thiếu/sai `X-Client-Message-Id` | 400 `CLIENT_MESSAGE_ID_INVALID` |
| ME-23 | Mọi 401 và 403 | cùng cấu trúc bao JSON, thông điệp tiếng Việt, `Cache-Control: no-store` |
| ME-24 | POST/PUT/DELETE tới `/auth/me` | không phải 200 |
| ME-25 | Hồi quy: login, register, logout (TC của 0032) vẫn đúng; endpoint khác vẫn từ chối; ArchUnit xanh | xanh |
| ME-26 | Log ứng dụng | không có Authorization, token, email; có `userId` MDC và được dọn sau request |
