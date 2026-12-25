# Test cases — backlog 0032 (logout mọi thiết bị)

Nguồn: [design-logout.md](../../decisions/design-logout.md) mục 11, [ADR 0020](../../decisions/0020-logout-api-contract.md). Mọi request qua HTTP thật có `X-Client-Message-Id`. "Session" = `family_id`.

| TC | Tình huống | Kết quả mong đợi |
|---|---|---|
| TC-01 | User có 3 session (đăng nhập 3 lần), JWT hợp lệ | 200, `revokedSessions=3`, cả 3 token `revoked_at` khác null |
| TC-02 | 1 session | 200, `revokedSessions=1` |
| TC-03 | Không có session (hoặc chỉ token đã hết hạn/đã thu hồi) | 200, `revokedSessions=0`, vẫn ghi sự kiện `LOGOUT` |
| TC-04 | Gọi logout lần hai và ba | 200, `revokedSessions=0` |
| TC-05 | Không gửi cookie refresh; gửi cookie rác; gửi cookie của user khác | 200; kết quả chỉ phụ thuộc `sub` của JWT; token user khác không bị đụng |
| TC-06 | Thiếu header Authorization / không phải Bearer | 401 `MISSING_ACCESS_TOKEN` |
| TC-07 | JWT hết hạn (đồng hồ cố định) | 401 `ACCESS_TOKEN_EXPIRED` |
| TC-08 | Sai chữ ký; bị sửa payload; `alg:none`; chuỗi rác | 401 `INVALID_ACCESS_TOKEN` |
| TC-09 | Sai `iss`; sai `aud`; thiếu `sub`/`exp`; `sub` không phải UUID | 401 `INVALID_ACCESS_TOKEN` |
| TC-10 | Gửi refresh token (chuỗi đục) hoặc JWT không phải access token vào Bearer | 401 `UNSUPPORTED_TOKEN_TYPE` (hoặc `INVALID_ACCESS_TOKEN` cho chuỗi không phải JWT; java-api ghi rõ quy tắc phân loại trong api-design) |
| TC-11 | User DISABLED, LOCKED, JWT hợp lệ | 200 |
| TC-12 | User đã xóa mềm, JWT hợp lệ | 200 |
| TC-13 | User không có vai trò/quyền nào | 200 |
| TC-14 | Lỗi DB khi thu hồi | rollback, 500, không có sự kiện, token còn nguyên |
| TC-15 | Lỗi khi ghi sự kiện | rollback, 500, token còn nguyên (không bị thu hồi dở) |
| TC-16 | Sau logout, dùng lại refresh token cũ | token đã `revoked_at`; kiểm phía DB (API refresh chưa có, phần HTTP làm ở lát 6b) |
| TC-17 | Hai logout đồng thời cùng user (3 family) | cả hai 200; tổng `revokedSessions` đúng 3; đúng 2 sự kiện `LOGOUT` |
| TC-18 | Thành công | `Set-Cookie` xóa: tên, `Path=/api/v1/auth`, `HttpOnly`, `SameSite=Lax`, `Max-Age=0`, `Secure` theo cấu hình; `Cache-Control: no-store`; không có token trong body |
| TC-19 | Sự kiện `LOGOUT` | `user_id` = `actor_user_id` = `sub`, metadata `scope=ALL_DEVICES`, `revokedSessions`, IP, user agent; không có token/cookie |
| TC-20 | Log ứng dụng | không có Authorization, access token, refresh token, giá trị cookie; có `userId` MDC, được dọn sau request |
| TC-21 | Thiếu/sai `X-Client-Message-Id` | 400 `CLIENT_MESSAGE_ID_INVALID` (ADR 0018) |
| TC-22 | Request có body JSON | body bị bỏ qua, không lỗi |
| TC-23 | Các phương thức khác (GET/PUT) tới `/auth/logout` | không phải 200; không đổi dữ liệu |
| TC-24 | Hồi quy: login/register vẫn công khai; endpoint khác vẫn 401 khi không token; 52 TC của 0031 vẫn xanh | xanh |
| TC-25 | Mọi 401 của logout | cùng cấu trúc bao JSON, thông điệp tiếng Việt, không lộ chi tiết nội bộ |
