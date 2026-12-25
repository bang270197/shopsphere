# QA report — backlog 0032 (đăng xuất mọi thiết bị, `POST /api/v1/auth/logout`)

**Ticket:** [backlog/0032-identity-logout-api.md](../../backlog/0032-identity-logout-api.md)
**Verdict:** PASS
**Date:** 2026-12-25
**Environment:** bản sao rsync của `backend/` trong scratchpad (không build trong `backend/` vì Java LS ghi đè `target/`); `mvnw package` -> `java -jar`, profile `dev`, cổng 28932, Postgres 16 thật (`postgres:16-alpine` qua docker, cổng 55433, container `qa32b-pg`), kiểm DB bằng `psql` trong container. Dữ liệu giả, secret JWT cục bộ (đã che trong script). Black-box: HTTP thật (Python `urllib`), JWT giả mạo tự ký bằng secret cục bộ để thử iss/aud/exp/claim.

**Counts:** 36 passed / 0 failed / 0 blocked (TC-01..25 gộp thành 25 mục; thêm 11 ca `QA-NN`). Test tự động: 926/926 x 3 lần.

## Build
| Hạng mục | Kết quả | Evidence |
|---|---|---|
| `sh ./mvnw -B clean verify` lần 1/2/3 (bản sao) | PASS: 926 test, 0 lỗi, 0 bỏ qua, BUILD SUCCESS cả ba (71s / 75s / 76s) | `qa-evidence/clean-verify-{1,2,3}.txt`, `clean-verify-summary.txt` |
| ArchUnit/module | PASS: `ModuleBoundaryTest` 3/3, `ControllerRulesTest` 4/4, `LoggingRulesTest` 3/3 | cùng file |
| `git diff` V1-V4 (`src/main/resources/db/migration`) | PASS: rỗng, không file migration mới/sửa | lệnh `git diff --stat` / `--name-only` không có dòng nào |

## Kết quả test case
| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | `qa-evidence/run.py` | 3 lần đăng nhập (3 family), logout kèm cookie: 200, `revokedSessions=3`, `psql` 3/3 `revoked_at` khác null |
| TC-02 | PASS | run.py | 1 session: 200, `revokedSessions=1`, 1/1 thu hồi |
| TC-03 | PASS | run2.py, run.py | Không session: 200, 0, có đúng 1 sự kiện `LOGOUT`. Token đã hết hạn (một family) hoặc đã thu hồi không được đếm (`revokedSessions=1` trên 2 family) |
| TC-04 | PASS | run.py | Lần 2 và 3: 200, 0; sự kiện `LOGOUT` ghi mỗi lần gọi (tổng 3) |
| TC-05 | PASS | run.py | Không cookie, cookie rác, cookie của user khác: 200; kết quả theo `sub`; token user khác nguyên vẹn (`0|2` chưa thu hồi) |
| TC-06 | PASS | run.py | Không header, `Basic`, `Bearer ` rỗng, `Bearer`: 401 `MISSING_ACCESS_TOKEN`. (`bearer x` chữ thường được coi là scheme hợp lệ: 401 `INVALID_ACCESS_TOKEN`, đúng RFC 7235) |
| TC-07 | PASS | run.py | JWT hết hạn: 401 `ACCESS_TOKEN_EXPIRED`, token DB không đổi. Token sắp hết hạn (exp +20s) vẫn 200 |
| TC-08 | PASS | run.py | Sai chữ ký, sửa payload, `alg:none`, HS512 đúng secret, `abc.def.ghi`, chuỗi rác, chữ ký rỗng, 2 phần: tất cả 401 `INVALID_ACCESS_TOKEN` |
| TC-09 | PASS | run.py | Sai `iss`, sai `aud`, thiếu `sub`/`exp`/`iss`/`aud`, `sub` không phải UUID, `nbf` tương lai: 401 `INVALID_ACCESS_TOKEN`. (`aud` dạng mảng có phần tử đúng được chấp nhận: 200, hợp lệ theo RFC 7519) |
| TC-10 | PASS | run.py | Refresh token (43 ký tự) và JWT hợp lệ thiếu `roles`/`perms` trong Bearer: 401 `UNSUPPORTED_TOKEN_TYPE`; quy tắc phân loại đúng như api-design ghi |
| TC-11 | PASS | run.py | DISABLED và LOCKED: 200, `revokedSessions=2`, 2/2 thu hồi |
| TC-12 | PASS | run2.py | Xóa mềm (`deleted_at`, DISABLED): 200, 2, 2/2 thu hồi |
| TC-13 | PASS | run2.py | Xóa `user_roles` + JWT roles/perms rỗng: 200 |
| TC-14 | PASS | run2.py | Trigger Postgres ép lỗi trên `UPDATE refresh_tokens`: 500 `INTERNAL_SERVER_ERROR` (bao JSON, tiếng Việt), 0/2 thu hồi, 0 sự kiện. Gỡ trigger: gọi lại 200, 2 |
| TC-15 | PASS | run2.py | Trigger ép lỗi khi `INSERT` sự kiện `LOGOUT`: 500, token vẫn 0/2 thu hồi (rollback cả bước thu hồi), 0 sự kiện |
| TC-16 | PASS | run2.py | Phía DB: sau logout không còn token chưa thu hồi và chưa hết hạn (API refresh chưa có, theo ticket) |
| TC-17 | PASS | run2.py | 2 logout đồng thời x 5 vòng (3 family): cả hai 200, tổng `revokedSessions`=3 mỗi vòng (3+0 hoặc 0+3), đúng 2 sự kiện `LOGOUT`. Thêm `QA-concurrent-8x`: 8 request đồng thời, 6 family: tổng 6, 8 sự kiện |
| TC-18 | PASS | run.py, run2.py | `Set-Cookie: refresh_token=; Path=/api/v1/auth; Max-Age=0; Expires=Thu, 01 Jan 1970...; HttpOnly; SameSite=Lax`, không Domain; `Cache-Control: no-store`; body không có token. Chạy lại với `REFRESH_COOKIE_SECURE=true`: có `Secure`, cùng thuộc tính với cookie lúc đăng nhập |
| TC-19 | PASS | `qa-evidence/db-logout-event.txt` | `user_id = actor_user_id = sub`, `ip_address=127.0.0.1`, `user_agent=QA-Agent/1.0`, metadata `{scope: ALL_DEVICES, reason: LOGOUT_ALL, clientMessageId, revokedSessions: 2}`; không có access/refresh token |
| TC-20 | PASS | `qa-evidence/app-log-scan.txt` | Toàn log (843 dòng): 0 `eyJ` (JWT), 0 `StrongPass`, 0 `refresh_token=`, không chuỗi 43 ký tự giống token (chỉ tên lớp và `invalid-<uuid>`), không giá trị Authorization (2 khớp "authorization" chỉ là stack trace `AuthorizationFilter`). Dòng service có ` userId=<uuid>`; 0 dòng `CorrelationFilter` (cuối request) còn `userId=`: MDC được dọn |
| TC-21 | PASS | run2.py, run3.py | Thiếu, rỗng, `xyz`, tháng 13, 16 chữ số, tiền tố có `-`: 400 `CLIENT_MESSAGE_ID_INVALID`; kiểm trước 401 (id sai + token rác -> 400). Mốc thời gian tương lai nhưng đúng lịch: 200 (ADR 0018 chỉ đòi đúng lịch, không đòi gần hiện tại) |
| TC-22 | PASS | run2.py | Body JSON sai, `Content-Type` lạ, body JSON hợp lệ: đều 200 |
| TC-23 | PASS | run2.py | GET/PUT/DELETE/PATCH kèm JWT hợp lệ: 401 `UNAUTHORIZED` (không 200), dữ liệu không đổi |
| TC-24 | PASS | run2.py, Build | login/register vẫn công khai (201/200); endpoint khác 401 khi không token và 401 khi có JWT hợp lệ (bộ lọc chỉ áp cho logout); login bỏ qua header Bearer rác (200); 926 test xanh gồm test 0031 |
| TC-25 | PASS | run2.py | 4 loại 401 (thiếu, rác, hết hạn, sai loại): cùng khóa `success/error{code,message,details}/timestamp`, `application/json`, thông điệp tiếng Việt khác nhau theo mã, không lộ tên lớp/exception/stack |
| QA-CORS | PASS | run3.py | Preflight từ `http://localhost:3000`: 200, cho phép `authorization`, `Allow-Credentials: true`; origin lạ: 403, không `Allow-Origin` |
| QA-unknown-user | PASS | run2.py | JWT hợp lệ của user không tồn tại: 200, 0 (đúng ghi chú 4 của ticket) |
| QA-login-ignores-bearer | PASS | run2.py | Header Authorization rác không làm hỏng login |
| QA-other-endpoint-closed | PASS | run2.py | `GET /api/v1/products` kèm JWT hợp lệ: 401 |

## UC
Các luồng UC chính (đăng xuất nhiều/1/0 session, idempotent), lỗi (thiếu/sai/hết hạn/sai loại token, 400, 500) và biên (DISABLED, xóa mềm, không vai trò, đồng thời) được phủ bởi các TC trên: không có UC nào FAIL.

## Not verified
- Frontend, rate limiting, API refresh/đồng thời refresh-logout (lát 6): ngoài phạm vi ticket.
- 503 khi lỗi hạ tầng tạm thời (mất kết nối DB): không ép được black-box ổn định; chỉ có test tự động của agent.
- Chạy `clean verify` trong `backend/` thật (Java LS ghi đè `target/`): chỉ chạy trên bản sao, giống mã nguồn hiện tại.
- Mutation testing: không làm.

## Phát hiện / ghi chú (không chặn)
1. (Thông tin) `JwtTokenServiceTest` hỏng sẵn có khi giờ thật vượt `2026-12-24T10:15Z`; agent đã sửa trong test, nay xanh 3/3 lần. PM quyết có giữ trong ticket.
2. (Thông tin) Cổng 18081 và container `qa32-pg` đã có tiến trình/container khác (không phải của qa) trên máy từ trước; qa dùng cổng 28932, 55433, container `qa32b-pg` riêng và không đụng tới chúng.
3. (Thông tin) Mọi request logout đều ghi sự kiện `LOGOUT` kể cả `revokedSessions=0` và user không tồn tại: khớp ADR/TC-03.

## Cleanup
Đã tắt app, xóa container `qa32b-pg`. Không dùng lệnh git ghi; không sửa mã sản phẩm, STATUS.md hay ticket. Script nằm ở `qa-evidence/*.py` (secret đã che).
