# Test cases — Backlog 0031: API đăng nhập

**Căn cứ:** [ADR 0019](../../decisions/0019-login-api-contract.md), [design-login.md](../../decisions/design-login.md) mục 13, [ticket 0031](../../backlog/0031-identity-login-api.md). Mọi request tới `/api/**` gửi `X-Client-Message-Id` hợp lệ (trừ khi ghi khác). Tài khoản thử là dữ liệu giả.

## Dữ liệu đầu vào (400)
| ID | Pri | Bước | Kỳ vọng |
|---|---|---|---|
| TC-01 | P0 | Thiếu `identifier` | 400 `VALIDATION_ERROR`, `details.identifier` |
| TC-02 | P0 | Thiếu `password` | 400, `details.password` |
| TC-03 | P0 | `identifier` rỗng / chỉ khoảng trắng / chỉ khoảng trắng Unicode | 400 `VALIDATION_ERROR`, `details.identifier` là thông điệp tiếng Việt của `IDENTIFIER_INVALID` (mã `IDENTIFIER_INVALID` là mã nội bộ của thông điệp, client không nhận mã này ở `error.code`) |
| TC-04 | P1 | `identifier` 256 ký tự | 400 |
| TC-05 | P0 | `password` > 72 byte: 73 byte UTF-8 (kể cả ký tự nhiều byte, 72 ký tự có dấu) | 400 `PASSWORD_TOO_LONG`, không cắt âm thầm |
| TC-06 | P1 | `password` chứa NUL hoặc surrogate lẻ | 400 `VALIDATION_ERROR`, `details.password` là thông điệp tiếng Việt của `PASSWORD_INVALID` (mã nội bộ của thông điệp, không phải `error.code`) |
| TC-07 | P0 | JSON sai cú pháp / trường lạ (`"role":"ADMIN"`) / `password` là số | 400 `VALIDATION_ERROR` |
| TC-08 | P0 | Thiếu hoặc sai `X-Client-Message-Id` | 400 `CLIENT_MESSAGE_ID_INVALID`, không xử lý đăng nhập |
| TC-09 | P1 | Mọi request 400 (kể cả mật khẩu ngắn) không tăng bộ đếm sai, không tạo sự kiện, không BCrypt | đúng |

## Xác thực
| ID | Pri | Bước | Kỳ vọng |
|---|---|---|---|
| TC-10 | P0 | Đăng nhập bằng username đúng | 200, đúng cấu trúc, `tokenType=Bearer`, `expiresIn=900` |
| TC-11 | P0 | Đăng nhập bằng email đúng | 200 |
| TC-12 | P0 | Username/email khác hoa/thường, có khoảng trắng hai đầu | 200 |
| TC-13 | P0 | Sai mật khẩu | 401 `INVALID_CREDENTIALS`, không token, không cookie |
| TC-14 | P0 | Username/email không tồn tại | 401, thân phản hồi giống hệt TC-13 (trừ `timestamp`) |
| TC-15 | P0 | Tài khoản xóa mềm (đúng mật khẩu) | 401 giống TC-13 |
| TC-16 | P0 | Tài khoản `DISABLED` (đúng và sai mật khẩu) | 401 giống TC-13; không mở khóa |
| TC-17 | P0 | Mật khẩu 7 ký tự (đúng định dạng nhưng ngắn) | 400 `PASSWORD_TOO_SHORT` (ADR 0019 điểm 13); không tăng bộ đếm, không có sự kiện |
| TC-18 | P1 | Không có chênh lệch thời gian lớn giữa user tồn tại sai mật khẩu và user không tồn tại (BCrypt giả) | test đo tương đối, ghi số liệu |

## Khóa tài khoản
| ID | Pri | Bước | Kỳ vọng |
|---|---|---|---|
| TC-19 | P0 | Sai lần 1–4 | 401, `failed_login_attempts` = 1..4, `status` vẫn ACTIVE |
| TC-20 | P0 | Sai lần 5 | 401, `status=LOCKED`, `locked_until = now + 15 phút`, có `LOGIN_FAILED` và `ACCOUNT_LOCKED` |
| TC-21 | P0 | Đang khóa, đúng mật khẩu | 423 `ACCOUNT_TEMPORARILY_LOCKED`, không có `lockedUntil` trong JSON, không token |
| TC-22 | P0 | Đang khóa, sai mật khẩu | 401; bộ đếm và `locked_until` không đổi; có `LOGIN_FAILED` |
| TC-23 | P0 | Hết 15 phút, đúng mật khẩu | 200; `ACCOUNT_UNLOCKED` một lần rồi `LOGIN_SUCCESS`; bộ đếm 0, `locked_until` rỗng |
| TC-24 | P0 | Hết 15 phút, sai mật khẩu | 401; `ACCOUNT_UNLOCKED`; bộ đếm = 1 |
| TC-25 | P0 | Đăng nhập thành công sau 4 lần sai | bộ đếm về 0 |
| TC-26 | P1 | Ranh giới thời gian: đúng tại `locked_until` | coi là hết khóa (theo `<=`) |
| TC-27 | P0 | `DISABLED` không tự mở sau 15 phút | vẫn 401 |

## Token và cookie
| ID | Pri | Bước | Kỳ vọng |
|---|---|---|---|
| TC-28 | P0 | JWT: chữ ký HS256 hợp lệ; `iss`, `aud`, `sub`=userId, `jti` duy nhất, `exp - iat = 900` | đúng |
| TC-29 | P0 | `roles` và `perms` đúng theo DB (CUSTOMER → 3 quyền); role/permission xóa mềm không có mặt | đúng |
| TC-30 | P0 | Cookie `refresh_token`: `HttpOnly`, `Path=/api/v1/auth`, `SameSite=Lax`, `Max-Age=604800`; `Secure` theo cấu hình | đúng |
| TC-31 | P0 | JSON không chứa refresh token, hash, bộ đếm, `lockedUntil`, `deleted_at` | đúng |
| TC-32 | P0 | `refresh_tokens`: đúng 1 dòng mới, `token_hash` 64 ký tự khác giá trị cookie, `family_id` mới, `expires_at` ≈ +7 ngày, `revoked_at` rỗng | đúng |
| TC-33 | P0 | Thất bại (mọi loại) không tạo dòng `refresh_tokens`, không `Set-Cookie` | đúng |
| TC-34 | P1 | Hai lần đăng nhập thành công → hai `family_id` khác nhau, token khác nhau | đúng |
| TC-35 | P0 | Thiếu hoặc ngắn `JWT_SECRET` ở profile không phải test | ứng dụng không khởi động |

## Audit, log, đồng thời
| ID | Pri | Bước | Kỳ vọng |
|---|---|---|---|
| TC-36 | P0 | Thành công → một `LOGIN_SUCCESS` (có IP, user-agent, `clientMessageId` trong metadata), `last_login_at` cập nhật | đúng |
| TC-37 | P0 | Sai → một `LOGIN_FAILED` (metadata `reason`), user không tồn tại → **không** có dòng nào trong bảng | đúng |
| TC-38 | P0 | Quét log toàn bộ: không mật khẩu, hash, token, cookie, email, identifier (kể cả băm), `Detail: Key` | 0 dòng |
| TC-39 | P0 | Mọi dòng log trong request có `requestId` và `clientMessageId`; sau xác thực thành công có `userId` MDC; MDC dọn sạch giữa các request | đúng |
| TC-40 | P0 | 20 request sai đồng thời cùng một user (HTTP thật) | `failed_login_attempts` = 5 (khóa đúng một lần), đúng một `ACCOUNT_LOCKED`; không mất lượt, không deadlock |
| TC-41 | P0 | Nhiều request đồng thời đúng lúc hết khóa | đúng một `ACCOUNT_UNLOCKED`, bộ đếm nhất quán |
| TC-42 | P1 | Đăng nhập thành công đồng thời cùng user | cả hai 200, mỗi lần một dòng `refresh_tokens` |
| TC-43 | P0 | Sự kiện thất bại được commit dù phản hồi 401 | đúng |

## Cấu hình và an toàn chung
| ID | Pri | Bước | Kỳ vọng |
|---|---|---|---|
| TC-44 | P0 | Chỉ `POST /api/v1/auth/login` mở; `GET` và đường dẫn khác `/auth` vẫn 401 | đúng |
| TC-45 | P0 | CORS: origin được phép nhận `Allow-Credentials: true` và `Allow-Origin` đúng origin (không `*`); origin lạ không có header CORS | đúng, cả trên 400/401 |
| TC-46 | P1 | `Accept` không phải JSON vẫn trả JSON | đúng |
| TC-47 | P0 | `User-Agent` quá dài / thiếu | không 500; cắt khi lưu sự kiện |
| TC-48 | P0 | Phản hồi 5xx không lộ stack trace/SQL; lỗi DB tạm thời → 503 `SERVICE_UNAVAILABLE` (nếu phân biệt được) hoặc 500 | đúng |
| TC-49 | P1 | `X-Forwarded-For` giả không đổi IP trong sự kiện | đúng |
| TC-50 | P1 | `toString()` của `LoginRequest` không in mật khẩu | đúng |
| TC-51 | P1 | ArchUnit: controller extends `BaseController`, không `org.slf4j`, không hard delete `User` | xanh |
| TC-52 | P1 | Hồi quy: đăng ký rồi đăng nhập được ngay bằng tài khoản vừa tạo | 200 |
| TC-53 | P2 | Dọn MDC `userId`: Tomcat một luồng; đăng nhập thành công của A (log có `userId` của A), rồi đăng nhập sai, user không tồn tại, request không xác thực, đăng nhập thành công của B | log của mọi request sau không có `userId` của A (chỉ dòng "Đăng nhập thành công" của B mang `userId` của B); `LoginMdcCleanupIntegrationTest` |
| TC-54 | P3 | Metadata `LOGIN_FAILED` khi tài khoản đang khóa: sai mật khẩu; đúng mật khẩu | sai mật khẩu: `reason=BAD_PASSWORD`; đúng mật khẩu: `reason=LOCKED` (cả 5 lần sai trước khi khóa cũng `BAD_PASSWORD`) |

*Rate limiting (trước đây đánh số TC-53..60; TC-53/54 nay dùng cho ca khác) chuyển sang ticket riêng, xem ADR 0019 điểm 15.*
