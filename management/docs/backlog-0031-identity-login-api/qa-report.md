# QA report — API đăng nhập `POST /api/v1/auth/login` (ticket 0031)

**Ticket:** [backlog/0031](../../backlog/0031-identity-login-api.md) · **ADR (thắng khi mâu thuẫn):** [0019](../../decisions/0019-login-api-contract.md) · **Thiết kế gốc:** [design-login.md](../../decisions/design-login.md) · **Test cases:** [test-cases.md](test-cases.md) (BA, TC-01..52) · **Use cases:** [use-case.md](use-case.md) · **API design:** [api-design-java-api.md](api-design-java-api.md)
**Verdict:** PASS
**Date:** 2026-12-24 · **Người kiểm:** `qa` (độc lập, black-box) · **Hợp đồng kiểm:** ADR 0019 (điểm 1-16) + test-cases.md; không có mâu thuẫn nào giữa test case và use case buộc phải chọn một bên (xem D-1 về cách đọc `IDENTIFIER_INVALID`).

| Phạm vi | Kết quả | Số liệu |
|---|---|---|
| TC-01..52 (BA) | **PASS** | **52 passed / 0 failed / 0 blocked** (ghi chú ở TC-03, 06, 26, 39, 50) |
| UC-1..UC-5 | **PASS** | cả luồng chính, lỗi, biên đều chạy bằng HTTP thật (mục 3) |
| `clean verify` ×3 liên tiếp | **PASS** | **870 / 0 lỗi / 0 chập chờn** cả ba lần (55,4 s / 59,1 s / 59,2 s) |
| QA-NN (QA tự đặt) | 16 ca, đều đạt kỳ vọng an toàn; 1 ghi chú P3 (QA-02) | mục 4 |
| Mutation (bản sao) | 74 biến thể: **70 bị bắt**, **3 lọt** (1 tương đương), 1 vá hỏng đã thay | mục 5; lọt thật: **M31** (P2), **M46** (P3) |
| Javadoc tiếng Việt, `git diff` V1-V4 | PASS có ghi chú | 3 constructor `private` của lớp tiện ích thiếu Javadoc (P3); `git diff` migration = 0 byte |

**Lỗi sản phẩm tìm được: không có lỗi chặn.** Phát hiện cần PM xử lý (không đổi verdict): **F-1** (P2, lỗ hổng test: dọn MDC `userId` không có test, đã chứng minh rò rỉ thật khi bỏ), **F-2** (P3, lỗ hổng test: `reason` audit khi khóa + sai mật khẩu), **F-3** (P3, `lower()` của Postgres làm `ALİCE` và `Kate` (Kelvin) đăng nhập được `alice`/`kate`), **F-4** (P3, wording TC-03/06), **F-5** (P3, dòng log truy cập của request đăng nhập thành công không có `userId`), **F-6** (P3, Javadoc), **F-7** (thông tin, DB sập mất 30 s mới ra 503).

## 1. Môi trường và cách chạy
- Postgres 16 tạm: `docker run -d --name qa-pg-0031 -p 55431:5432 -e POSTGRES_DB=shopsphere -e POSTGRES_USER=qauser -e POSTGRES_PASSWORD=qapass postgres:16` (dữ liệu giả, DB trống do Flyway V1-V4 dựng; đã xóa khi xong). Truy vấn bằng `docker exec ... psql`.
- Ứng dụng: bản sao `backend/` trong scratchpad (`rsync` không `target`), build `./mvnw -B -o -DskipTests package`, chạy `java -jar` **profile dev** (mặc định, `com.shopsphere=DEBUG`), cổng **8081**, secret dev mặc định; `REFRESH_COOKIE_SECURE` mặc định `false`. Đã kiểm `diff -rq` bản sao với `backend/src` thật: giống hệt, QA không sửa mã sản phẩm. Hai lần chạy phụ: **prod** cổng 8082 (secret 40 ký tự, `REFRESH_COOKIE_SECURE=true`) và 11 lần khởi động thử cho TC-35.
- `curl` 8.7 thật tới `127.0.0.1`, mỗi request kèm `X-Client-Message-Id: anonymous-<yyyyMMddHHmmssSSS UTC>` (trừ ca TC-08 / ca thử riêng); `jq`, `python3` (giải mã và kiểm HMAC JWT), `shasum`. Script đặt ngoài `backend/` (bản sao trong `qa-evidence/helper-*`).
- Dữ liệu: 18 tài khoản giả đăng ký qua `POST /auth/register`; trạng thái đặc biệt (xóa mềm, `DISABLED`, `locked_until` về quá khứ, khóa tay) đặt bằng `psql`.
- `clean verify` ×3: `sh ./mvnw -B clean verify` trong `backend/` (Testcontainers). Mutation chạy trên **bản sao** (`./mvnw -B -o test`, 870 test mỗi lần, 3 bản sao song song).
- Không lệnh git ghi nào (chỉ `git status`/`git diff` đọc). Không token, cookie, mật khẩu thật trong evidence: `Set-Cookie` và `accessToken` được thay `<REDACTED>`/`<JWT>`; chỉ claim giải mã của token giả.

## 2. Kết quả TC-01..52

Viết tắt evidence: `v` = `tc01-04-validation.txt`, `v2` = `tc05-09-17-validation.txt`, `cors` = `tc44-46-security-cors-accept.txt`, `L1` = `app1-dev-debug.log`, `mut` = `mutation-results.txt`, `mvn` = `mvn-verify-3runs.txt`.

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | `v` | `{"password":..}` → 400 `VALIDATION_ERROR`, `details.identifier` = "Trường này là bắt buộc"; `identifier:null` cũng vậy |
| TC-02 | PASS | `v` | thiếu `password` → 400, `details.password` |
| TC-03 | PASS (D-1) | `v` | rỗng, `"   "`, và chuỗi U+3000/U+00A0/U+2003/U+2028 → 400 `details.identifier` = "Tên đăng nhập hoặc email không được để trống và tối đa 255 ký tự". Mã `IDENTIFIER_INVALID` là mã thông điệp nội bộ; client chỉ thấy câu tiếng Việt (giống `register`), xem D-1 |
| TC-04 | PASS | `v` | 256 ký tự → 400; **255 → 401** (biên đúng); NUL `\u0000` → 400; surrogate lẻ `\ud800` → 400 |
| TC-05 | PASS | `v2` | 72 byte ASCII → 401 (qua validation); 36×"á" = 72 byte → 401; 73 byte, 36×"á"+"a", 72×"á" (144 byte), 19×😀 (76 byte) → 400 "Mật khẩu quá dài (tối đa 72 byte...)"; không cắt âm thầm (mật khẩu 73 byte không bao giờ tới BCrypt). Mutation M20 (72→100) bị bắt |
| TC-06 | PASS (D-1) | `v2` | NUL và surrogate lẻ trong mật khẩu → 400 "...không được chứa ký tự NUL hoặc ký tự Unicode không hợp lệ" |
| TC-07 | PASS | `v2` | JSON cụt, trường lạ `"role":"ADMIN"`, `password` là số, `identifier` là số, body rỗng, mảng `[]`, `password` là object, khóa trùng (`identifier` hai lần) → 400 `VALIDATION_ERROR` dạng bao (`details` `{}`); `Content-Type: text/plain` → 415 `UNSUPPORTED_MEDIA_TYPE` |
| TC-08 | PASS | `tc08-header.txt` | thiếu header; `bad`; thiếu một chữ số; tháng 13; thừa chữ `x`; chỉ khoảng trắng; `srv-abc`; hai header → tất cả 400 `CLIENT_MESSAGE_ID_INVALID`, không `X-Client-Message-Id` trong phản hồi; **events +0** và bộ đếm không đổi (chỉ lần gửi header hợp lệ cuối mới +1 `LOGIN_SUCCESS`); header hợp lệ được echo |
| TC-09 | PASS | `v2`, `tc09-no-bcrypt-latency.txt` | 6 lần liên tiếp mật khẩu 7 ký tự + 9 kiểu 400 khác: bộ đếm `carol` chỉ tăng đúng số lần 401 thật (2), events +2 (đúng 2 `LOGIN_FAILED`); độ trễ HTTP 400 median **1 ms** (0-16 ms) so với 401/200 ~60-70 ms (BCrypt cost 10): không chạy BCrypt |
| TC-10 | PASS | `tc10-12-success.txt` | `alice` đúng → 200, `data{accessToken, tokenType:"Bearer", expiresIn:900, user{id,username,email,status:"ACTIVE",roles:["CUSTOMER"]}}`, `Cache-Control: no-cache, no-store`, đúng một `Set-Cookie` |
| TC-11 | PASS | `tc10-12-success.txt` | đăng nhập bằng email → 200 |
| TC-12 | PASS | `tc10-12-success.txt` | `ALICE`, `Alice`, `"  alice  "`, tab/newline hai đầu, `ALICE@EXAMPLE.COM`, `"  Alice@Example.com "`, U+3000 và U+00A0/U+2003 hai đầu → 8/8 200; `alice` có đúng 10 `LOGIN_SUCCESS` cho 10 lần |
| TC-13 | PASS | `tc13-16-indistinguishable.txt` | sai mật khẩu → 401 `INVALID_CREDENTIALS` "Tên đăng nhập, email hoặc mật khẩu không đúng"; không `accessToken`, **0** `Set-Cookie` |
| TC-14 | PASS | idem | username lạ và email lạ → 401. So **từng byte** (bỏ `X-Request-Id`, `X-Client-Message-Id`, `Date`, `timestamp`): 9 phản hồi (sai MK, user lạ, email lạ, xóa mềm ×3, DISABLED ×3) có cùng SHA-256 → IDENTICAL; kể cả 401 "đang khóa + sai MK" (QA-10) |
| TC-15 | PASS | idem | xóa mềm (`deleted_at` đặt bằng psql), đúng MK/sai MK/bằng email → 401 giống TC-13; `heidi` không có sự kiện nào ngoài `USER_REGISTERED`; 0 dòng `refresh_tokens` |
| TC-16 | PASS | idem, `tc23-27-unlock.txt` | `DISABLED` đúng và sai MK, bằng username/email → 401 giống TC-13; `status` vẫn `DISABLED`, bộ đếm không đổi, 0 `ACCOUNT_UNLOCKED`; có `LOGIN_FAILED` reason `DISABLED` |
| TC-17 | PASS | `v2` | `Short12` (7 ký tự), mật khẩu rỗng → 400 `details.password` "Mật khẩu phải có ít nhất 8 ký tự"; 6 lần liên tiếp không tăng bộ đếm, không sự kiện, không BCrypt |
| TC-18 | PASS | `tc18-timing.txt` | 12 request mỗi loại, median: user không tồn tại **58 ms**, xóa mềm 59 ms, DISABLED 61 ms, user tồn tại sai MK **62 ms** (chênh ≈ 4 ms, cùng cost). Mutation M02/M42/M56 (bỏ/giảm BCrypt giả) đều bị bắt |
| TC-19 | PASS | `tc19-22-lock.txt` | `frank` sai lần 1-4: 401, `ACTIVE\|1..4\|null`, không cookie |
| TC-20 | PASS | idem | lần 5: 401, `LOCKED\|5\|locked_until`, `locked_until - now = 15,00 phút`; sự kiện `LOGIN_FAILED`×5 + `ACCOUNT_LOCKED`×1; metadata `{"lockMinutes":15,"failedAttempts":5,"clientMessageId":...}` |
| TC-21 | PASS | idem | khóa + đúng MK (cả username lẫn email) → 423 `ACCOUNT_TEMPORARILY_LOCKED`, JSON không có `lockedUntil`, không token, 0 cookie, 0 refresh_tokens, trạng thái không đổi |
| TC-22 | PASS | idem | khóa + sai MK ×3 → 401; bộ đếm 5 và `locked_until` **byte-for-byte không đổi**; thêm 3 `LOGIN_FAILED` (reason `BAD_PASSWORD`, lần 423 là `LOCKED`) |
| TC-23 | PASS | `tc23-27-unlock.txt` | `locked_until` đẩy về quá khứ bằng psql; đúng MK → 200; `ACTIVE\|0\|null`; thứ tự theo `created_at`: `ACCOUNT_UNLOCKED` (metadata `reason:LOCK_EXPIRED`) rồi `LOGIN_SUCCESS`; lần đăng nhập kế tiếp không thêm `ACCOUNT_UNLOCKED` |
| TC-24 | PASS | idem | hết hạn + sai MK → 401; `ACTIVE\|1\|null`; `ACCOUNT_UNLOCKED` rồi `LOGIN_FAILED`; sai tiếp → bộ đếm 2 |
| TC-25 | PASS | idem | 4 sai → `ACTIVE\|4`, đúng → 200, `ACTIVE\|0`; sai tiếp → 1 |
| TC-26 | PASS (giới hạn) | idem | `locked_until = now()` (đã qua khi request tới) → 200; `now()+30 s` → 423. **Không ép được đồng hồ ứng dụng về đúng micro-giây `locked_until` qua HTTP**: tính bao hàm `<=` được bảo vệ bằng test `boundaryAtLockedUntilIsInclusive`, `unlockBoundaryIsInclusive`, và mutation M03a/M03b (đổi `<=` thành `<`) bị bắt |
| TC-27 | PASS | idem | `DISABLED` với `locked_until` quá khứ + bộ đếm 5, đúng và sai MK → 401, vẫn `DISABLED\|5`, 0 `ACCOUNT_UNLOCKED`. Thêm: khóa tay (`LOCKED`, không `locked_until`) → 401 cả đúng MK, không tự mở (khớp "Assumptions" của use-case) |
| TC-28 | PASS | `tc28-34-token-cookie.txt`, `tc28-tamper.txt` | header `{"typ":"JWT","alg":"HS256"}`; claims đúng bộ `sub,iss,aud,iat,exp,jti,roles,perms`; `sub` = `users.id`; `iss=shopsphere`; `aud=shopsphere-api` (chuỗi); `exp-iat = 900`; `jti` UUID khác nhau giữa hai token; **chữ ký HMAC-SHA256 tính lại bằng secret dev khớp**, sai secret → không khớp; sửa payload (`roles=ADMIN`), sửa 2 ký tự chữ ký, `alg:none` → đều không hợp lệ; token prod ký bằng secret prod, không hợp lệ với secret dev |
| TC-29 | PASS | `tc29-roles-perms.txt` | CUSTOMER → `perms = [order:create, order:read_own, product:read]` (3 quyền); xóa mềm `role_permission` `order:create` → còn 2; xóa mềm `permission` `product:read` → còn 2; xóa mềm role STAFF của user hai role → chỉ còn CUSTOMER; xóa mềm `user_roles` CUSTOMER → chỉ còn STAFF; user có ADMIN+CUSTOMER → `roles` sắp xếp, `perms` là hợp; đã hoàn nguyên. Mutation M38c/M39c/M53-M55 (bỏ cả hai lớp lọc xóa mềm) bị bắt |
| TC-30 | PASS | `tc10-12-success.txt`, `tc30-secure-cookie-prod.txt` | dev: `Set-Cookie: refresh_token=<..>; Path=/api/v1/auth; Max-Age=604800; Expires=...; HttpOnly; SameSite=Lax` (không `Secure`, không `Domain`); prod với `REFRESH_COOKIE_SECURE=true`: có thêm `Secure`. Giá trị cookie 43 ký tự base64url (256 bit) |
| TC-31 | PASS | `tc28-34-token-cookie.txt` | khóa `data`: `accessToken, expiresIn, tokenType, user`; `user`: `email, id, roles, status, username`; JSON chứa giá trị cookie: **0**; chứa `refresh/hash/lockedUntil/deleted/failed/password`: **0** (không phân biệt hoa/thường) |
| TC-32 | PASS | idem | `dave` trước 0 dòng → sau 1 dòng: `token_hash` dài **64**, bằng `sha256(cookie)` và **khác** giá trị cookie, `revoked_at` rỗng, `replaced_by` rỗng, `expires_at - created_at` = 6,9999999983 ngày, `ip_address=127.0.0.1`, `user_agent=curl/8.7.1`, `family_id` UUID; `last_login_at` đã đặt |
| TC-33 | PASS | `tc52-consistency.txt`, TC-13..16, 21 | sau mọi loại thất bại (sai MK, user lạ, xóa mềm, DISABLED, 423, 400): 0 `Set-Cookie`, 0 dòng `refresh_tokens` mới; tổng kết: với 18 user, số `refresh_tokens` = số `LOGIN_SUCCESS` (**lệch 0**) |
| TC-34 | PASS | `tc28-34-token-cookie.txt` | hai lần đăng nhập: 2 dòng, **2 `family_id` khác nhau**, 2 hash khác nhau, cookie và `jti` khác nhau |
| TC-35 | PASS | `tc35-jwt-secret-startup.txt`, `startup-refused-*.log` | **prod:** thiếu, rỗng, toàn khoảng trắng, `CHANGE_ME_LOCAL_ONLY_...` (dài ≥ 32), 31 byte ASCII, 22 byte (11 ký tự "ư") → **không khởi động** (`Refusing to start...`, không in giá trị secret, không in mật khẩu DB); 32 byte → khởi động. **dev:** `tooshort` → không khởi động; không đặt hoặc đặt placeholder dài → khởi động (đúng ADR: dev khoan nhượng) |
| TC-36 | PASS | `tc36-37-47-49-audit.txt` | `LOGIN_SUCCESS`: `result=SUCCESS`, `ip=127.0.0.1`, `user_agent=curl/8.7.1`, metadata `{"clientMessageId":"anonymous-..."}`; `last_login_at` đặt; mọi `LOGIN_*`/`ACCOUNT_*` đều có `clientMessageId` (0 thiếu) |
| TC-37 | PASS | idem, `tc13-16-...` | `LOGIN_FAILED`: `FAILURE`, `{"reason":"BAD_PASSWORD","failedAttempts":n,"clientMessageId":...}`; user không tồn tại (30 request) và xóa mềm: **không dòng nào** (mọi `user_id` trong bảng đều thuộc `users`, 0 NULL); khóa metadata toàn bảng chỉ có `clientMessageId, failedAttempts, lockMinutes, reason, role` |
| TC-38 | PASS | `log-scan-all-runs.txt`, `log-scan-app1.txt` | quét toàn bộ log 13 lần chạy (dev DEBUG 1 450 dòng, prod, 11 lần khởi động thất bại/thành công), đã chứng minh scanner nhạy (dòng giả có mật khẩu/hash/JWT/email/`Detail: Key` bị bắt đủ 7 nhóm): **0** dòng chứa mật khẩu thử, `$2a$`, JWT `eyJ`, `refresh_token`/`Set-Cookie`/`Authorization`, email, `example.com`, `Detail: Key`, bất kỳ username/identifier đã dùng (kể cả `ghostuser`, `nobody`), chuỗi 43 ký tự, `jdbc:`/`qapass`/giá trị secret. Ngoại lệ đã kiểm tay: tên biến `JWT_SECRET` trong thông báo từ chối khởi động (không có giá trị) |
| TC-39 | PASS (F-1, F-5) | `log-scan-app1.txt`, `m31-mdc-leak-proof.txt` | 563 request có log: **0** thiếu `requestId`/`clientMessageId`, **0** request có hơn một `clientMessageId` (kể cả 300+ request song song, 30 luồng, Tomcat dùng lại luồng); ngoại lệ hợp lệ: `OPTIONS` và `/actuator/health` (không bắt buộc mã). `userId` MDC chỉ xuất hiện ở dòng `Đăng nhập thành công` của đúng request 200 (151 dòng, 0 sai chỗ, mọi id thuộc `users`), không rò sang request khác (0 dòng có hai `userId=`). **Nhưng** test tự động không có ca nào chặn việc quên dọn `userId` (M31 lọt; đã chứng minh rò rỉ thật) → F-1; dòng truy cập `POST ... -> 200` không có `userId` → F-5 |
| TC-40 | PASS | `tc40-concurrent-wrong.txt` | **20 request sai song song** cùng user: 20×401; `LOCKED\|5`; **1** `ACCOUNT_LOCKED`; 20 `LOGIN_FAILED` (5 mang `failedAttempts` 1..5, 15 sau khi khóa không đếm); lặp thêm 5 user × 30 request song song và 5 user × 10 request song song (25 luồng): mọi user `LOCKED\|5` và đúng 1 `ACCOUNT_LOCKED`; 0 `deadlock`/`could not serialize` trong log |
| TC-41 | PASS | `tc41-42-concurrent-expiry.txt` | hết khóa, 12 request đúng song song: 12×200, **1** `ACCOUNT_UNLOCKED`, 12 `LOGIN_SUCCESS`, 12 refresh_tokens, `ACTIVE\|0`; 3 request sai: 3×401, 1 unlock, `ACTIVE\|3`; trộn 6 đúng + 6 sai: 6×200/6×401, 1 unlock, `ACTIVE\|0`; username + email trộn: 10×200, 1 unlock; **lặp 10 vòng** × 8 request: mọi vòng đúng 1 unlock, 8 success, 8 refresh, `ACTIVE\|0` (0 chập chờn). Mutation M01 (bỏ khóa dòng) bị bắt |
| TC-42 | PASS | idem | 10 đăng nhập đúng song song cùng user: 10×200, 10 `LOGIN_SUCCESS`, 10 dòng `refresh_tokens`, 10 `family_id` khác nhau |
| TC-43 | PASS | `tc19-22-lock.txt` | mọi 401 sai mật khẩu đều để lại bộ đếm + `LOGIN_FAILED` đã commit (đọc từ psql ngay sau phản hồi 401); mutation M13 (ném exception làm rollback) bị bắt (10 test đỏ) |
| TC-44 | PASS | `cors` | `GET/PUT/DELETE/PATCH` `/api/v1/auth/login` → 401 `UNAUTHORIZED`; `POST` tới `/api/v1/auth`, `/auth/`, `/login/`, `/logins`, `/refresh`, `/logout`, `/login/x`, `/users`, `/login.json`, `/login;a=b` → 401; `/actuator/health` 200. Mutation M27 (mở `/auth/**`) bị bắt |
| TC-45 | PASS | `cors` | `Origin: http://localhost:3000`: 200, 401, 400 (validation), 400 (thiếu mã tương quan), 423, 415 đều có `Access-Control-Allow-Origin: http://localhost:3000` (đúng origin, không `*`) + `Access-Control-Allow-Credentials: true` + `Expose-Headers: X-Request-Id, X-Client-Message-Id`; preflight `OPTIONS` có `Allow-Credentials`, `Allow-Headers: content-type, x-client-message-id`. Origin lạ `https://evil.example`, `null`, `http://localhost:3000.evil.example`, `https://localhost:3000`, `http://localhost:3001` → 403 "Invalid CORS request" **không** header CORS, request không được xử lý; không `Origin` → không header CORS. Ghi chú: `Origin: http://LOCALHOST:3000` (host viết hoa) được nhận và echo nguyên văn (tên host không phân biệt hoa/thường theo RFC; không lộ gì thêm). M26 bị bắt |
| TC-46 | PASS | `cors` | `Accept: application/xml`, `text/html`, `text/plain`, `*/*`, `image/png` → vẫn `Content-Type: application/json` |
| TC-47 | PASS | `tc36-37-47-49-audit.txt` | User-Agent 5 000 ký tự → 200 (và 401); cột sự kiện và `refresh_tokens` **cắt còn 500**; 600 ký tự "é" → 500 ký tự; header `User-Agent:` rỗng/không gửi → 200, cột = NULL; không 500. M29 bị bắt |
| TC-48 | PASS (F-7) | `tc48-db-down.txt` | `docker pause` Postgres: đăng nhập user có thật và user lạ → **503** `SERVICE_UNAVAILABLE` "Hệ thống tạm thời chưa sẵn sàng...", không stack/SQL/địa chỉ DB trong thân; log chỉ ghi tên loại lỗi; `unpause` → đăng nhập 200 lại bình thường. Lỗi bất ngờ khác (500) do test `infrastructureFailuresAre503Or500WithoutLeaks`; M34 bị bắt |
| TC-49 | PASS | `tc36-37-47-49-audit.txt` | `X-Forwarded-For: 6.6.6.6`, `X-Real-IP`, `Forwarded: for=8.8.8.8` → sự kiện và `refresh_tokens` đều ghi `127.0.0.1`. M28 bị bắt |
| TC-50 | PASS (không black-box được) | `mvn`, `mut` | `LoginRequest.toString()` = `LoginRequest[identifier=***, password=***]` (đọc mã); test `toStringRevealsNothing`; mutation M32 (in mật khẩu) bị bắt; log quét (TC-38) không có mật khẩu |
| TC-51 | PASS | `mvn` | `ControllerRulesTest` 4/4, `UserHardDeleteRuleTest` 2/2, `LoggingRulesTest` 3/3, `ModuleBoundaryTest` 3/3, `SoftDeleteRestrictionTest` 6/6, cả ba lần |
| TC-52 | PASS | `tc52-consistency.txt` | đăng ký `fresh01` → 201, ngay sau đó đăng nhập bằng username và email → 200 (`roles:["CUSTOMER"]`) |

## 3. Use cases
| UC | Kết quả | Bằng chứng |
|---|---|---|
| UC-1 Đăng nhập thành công | PASS | TC-10..12, 28..32, 34, 36, 52; hậu điều kiện: 1 dòng `refresh_tokens`, 1 `LOGIN_SUCCESS`, bộ đếm 0 |
| UC-2 Thất bại (4 nguyên nhân cùng một 401) | PASS | TC-13..16, 18, 33, 37; 401 giống hệt từng byte |
| UC-3 Khóa sau 5 lần sai (+ 423 / 401 khi đang khóa) | PASS | TC-19..22, 40, 43 |
| UC-4 Mở khóa lazy | PASS | TC-23..27, 41 |
| UC-5 Dữ liệu sai | PASS | TC-01..09, 17 |

## 4. QA-NN của riêng QA (báo riêng, không đổi verdict)
Evidence: `qa-extra.txt`, `tc08-header.txt`, `cors`.

| ID | Status | Notes |
|---|---|---|
| QA-01 | PASS | SQL injection (`alice' OR '1'='1`, `'--`, `;DROP TABLE...`), ký tự LIKE (`al%`, `a_ice`, `%`, `_____`), `\` → toàn 401; bảng `users` còn nguyên (so sánh `lower() =`, không `like`) |
| QA-02 | PASS (F-3) | `ALİCE` (U+0130) → 200 vào `alice`; `Kate` (K Kelvin U+212A) → 200 vào `kate`; chữ rộng `ｋate`, `alice` + U+200B, `alıce` (ı không chấm) → 401. Đây là `lower()` của Postgres; mật khẩu vẫn bắt buộc |
| QA-03 | PASS | JSON trùng khóa → 400; body 2 MB (trường lạ) và identifier 2 MB → 400, không 500 |
| QA-04 | PASS | mật khẩu có khoảng trắng đầu/cuối (` Spacey Pass1 `): đúng nguyên văn → 200, đã cắt → 401 (không cắt, bộ đếm tăng) |
| QA-05 | PASS | mật khẩu NFC "Mậtkhẩu123" đăng ký, đăng nhập NFC → 200, **NFD → 401** (không chuẩn hóa Unicode, đúng ADR). Dòng `NFC: 400` trong evidence là một lệnh thăm dò gõ sai của QA, không phải hành vi sản phẩm |
| QA-06 | PASS | `HEAD`→401, `OPTIONS` không `Origin`→401, `TRACE`→400 |
| QA-07 | PASS | `Cookie: refresh_token=abc; JSESSIONID=zzz` gửi kèm login → 200 bình thường; không `Set-Cookie` thừa (đúng một) |
| QA-08 | PASS | 401 của "đang khóa + sai MK" **giống từng byte** 401 thường (`cmp` IDENTICAL) |
| QA-09 | PASS | 423 không có `Set-Cookie` |
| QA-10 | PASS | `Content-Type: application/json; charset=UTF-8` → 200 |
| QA-11 | PASS | mật khẩu 8 dấu cách → 401 (không bị coi là rỗng, không tính 400) |
| QA-12 | PASS | username có `@` (`a@b.cc`) không đăng ký được (400) → không thể có hai tài khoản cùng khớp một identifier (`findByIdentifier` trả `Optional`) |
| QA-13 | PASS | `Authorization: Bearer <token hợp lệ>` tới `/api/v1/users` → 401 (chưa có xác thực bearer, là lát 4; không lộ gì) |
| QA-14 | PASS | `Accept`/`Content-Type` charset, `X-Client-Message-Id` prefix `alice-...` hợp lệ và được echo |
| QA-15 | PASS | độ trễ: 400 median 1 ms; 401 có BCrypt median 161 ms khi 30 luồng song song (CPU), 60 ms khi đơn lẻ |
| QA-16 | PASS (F-7) | DB sập: 503 sau 30,0 s (`HikariCP connectionTimeout` mặc định), không treo thêm |

## 5. Mutation (phá thử trên bản sao, ghi test nào đỏ)
Bản sao `backend/` trong scratchpad, 3 bản sao song song; mỗi biến thể: vá một chỗ (bản vá phải khớp đúng 1 lần), chạy `./mvnw -B -o test` (870 test), ghi các test đỏ, hoàn nguyên. Chỉ sửa **bản sao**; `diff -rq` xác nhận `backend/src` gốc không đổi. Định nghĩa: `qa-evidence/mutation-definitions-batch1.py`, `-batch2.py`; kết quả thô: `qa-evidence/mutation-results.txt`.

**Tổng: 74 biến thể → 70 bị bắt, 3 lọt (M31, M39 tương đương, M46), 1 vá hỏng (M38, thay bằng M38c).**

### Biến thể lọt (cần PM xử lý)
| ID | Phá gì | Hậu quả thật | Mức |
|---|---|---|---|
| **M31** | bỏ `ThreadContext.remove(MDC_USER_ID)` trong `finally` của `AuthController.login` | **không phải biến thể tương đương.** Đã dựng bản sao, Tomcat 1 luồng: sau một đăng nhập thành công, **mọi dòng log của các request sau trên cùng luồng** mang `userId` của người trước (kể cả `GlobalExceptionHandler`, `CorrelationFilter`, và request đăng nhập của user không tồn tại) — `m31-mdc-leak-proof.txt`. 870 test vẫn xanh. `CorrelationFilter` chỉ dọn `requestId`/`clientMessageId`, không dọn `userId`, nên `finally` của controller là chốt duy nhất. Test cho TC-39 "MDC dọn sạch giữa các request" chỉ phủ hai khóa đầu | **P2 (lỗ hổng test)**: F-1 |
| **M46** | ghi `reason` luôn là `LOCKED` khi tài khoản đang khóa, kể cả sai mật khẩu | audit sai lý do (đúng ra `BAD_PASSWORD`). Hành vi thật đúng (đã đo: `BAD_PASSWORD BAD_PASSWORD ... LOCKED BAD_PASSWORD`), nhưng không test nào khẳng định `metadata.reason` ở nhánh "khóa + sai MK" | **P3 (lỗ hổng test)**: F-2 |
| M39 | bỏ `ur.deletedAt is null` trong truy vấn roles | **tương đương**: `UserRole` còn `@SQLRestriction("deleted_at IS NULL")`. Khi bỏ **cả hai lớp** (M39c) → bị bắt. Tương tự M38 (vá hỏng) → M38c, M53, M54, M55 đều bị bắt | — |

### Mọi biến thể (kết quả từng cái)
| ID | Biến thể | Kết quả | Số đỏ | Test đầu tiên bắt được |
|---|---|---|---|---|
| M01 | bỏ khóa dòng PESSIMISTIC_WRITE | bị bắt | 3 đỏ | `LoginApiIntegrationTest.concurrentRequestsAtExpiryUnlockExactlyOnce`, `LoginApiIntegrationTest.fourConcurrentWrongPasswordsLoseNoCount` |
| M02 | bỏ BCrypt giả khi không có user | bị bắt | 2 đỏ | `LoginApiIntegrationTest.unknownUserStillRunsOneBcryptAndTimingIsSimilar`, `AuthLoginServiceTest.unknownIdentifierRunsDummyBcryptAndSameError` |
| M03a | ranh giới <= thành < ở unlockIfExpired (đúng mốc vẫn khóa) | bị bắt | 3 đỏ | `LoginApiIntegrationTest.boundaryAtLockedUntilIsInclusive`, `UserLoginPolicyTest.unlockBoundaryIsInclusive` |
| M03b | ranh giới ở isTemporarilyLocked (đúng mốc vẫn khóa) | bị bắt | 1 đỏ | `UserBehaviorTest.temporaryLockExpiresNaturally` |
| M04a | tăng bộ đếm khi đang khóa và sai mật khẩu | bị bắt | 3 đỏ | `LoginApiIntegrationTest.lockedAccountWithWrongPasswordIs401WithoutExtendingLock`, `LoginApiIntegrationTest.twentyConcurrentWrongPasswordsLockExactlyOnce` |
| M04b | kéo dài khóa khi đang khóa và sai mật khẩu | bị bắt | 3 đỏ | `LoginApiIntegrationTest.lockedAccountWithWrongPasswordIs401WithoutExtendingLock`, `LoginApiIntegrationTest.twentyConcurrentWrongPasswordsLockExactlyOnce` |
| M05a | lộ 423 khi sai mật khẩu | bị bắt | 6 đỏ | `LoginApiIntegrationTest.corsAllowsCredentialsForConfiguredOriginOnly`, `LoginApiIntegrationTest.failuresNeverCreateRefreshTokensOrCookies` |
| M05b | 423 cả với khóa tay (không locked_until) | bị bắt | 2 đỏ | `LoginApiIntegrationTest.manuallyLockedAccountStaysLocked`, `LoginWriterTest.manualAdminLockIs401EvenWithCorrectPassword` |
| M06 | ghi identifier vào log (user không tồn tại) | bị bắt | 2 đỏ | `LoginApiIntegrationTest.logsNeverContainSecretsOrIdentifiers`, `AuthLoginServiceTest.logsNeverContainSecretsOrIdentifier` |
| M06b | ghi mật khẩu vào log khi sai | bị bắt | 2 đỏ | `LoginApiIntegrationTest.logsNeverContainSecretsOrIdentifiers`, `AuthLoginServiceTest.logsNeverContainSecretsOrIdentifier` |
| M07 | refresh token lọt vào JSON (trường email của user) | bị bắt | 4 đỏ | `LoginApiIntegrationTest.identifierIsCaseInsensitiveAndTrimmed`, `LoginApiIntegrationTest.jsonNeverExposesRefreshTokenOrInternals` |
| M08a | bỏ HttpOnly | bị bắt | 2 đỏ | `LoginApiIntegrationTest.refreshCookieHasRequiredAttributes`, `LoginCookieSecureIntegrationTest.cookieIsSecureAndHonoursConfiguredLifetime` |
| M08b | SameSite Lax thành None | bị bắt | 2 đỏ | `LoginApiIntegrationTest.refreshCookieHasRequiredAttributes`, `LoginCookieSecureIntegrationTest.cookieIsSecureAndHonoursConfiguredLifetime` |
| M08c | Path cookie thành / | bị bắt | 2 đỏ | `LoginApiIntegrationTest.refreshCookieHasRequiredAttributes`, `LoginCookieSecureIntegrationTest.cookieIsSecureAndHonoursConfiguredLifetime` |
| M08d | Secure bị bỏ qua cấu hình | bị bắt | 1 đỏ | `LoginCookieSecureIntegrationTest.cookieIsSecureAndHonoursConfiguredLifetime` |
| M08e | Max-Age sai (1 ngày) | bị bắt | 1 đỏ | `LoginApiIntegrationTest.refreshCookieHasRequiredAttributes` |
| M09a | quên đổi exp (60 phút trong mã) | bị bắt | 4 đỏ | `LoginApiIntegrationTest.accessTokenIsAValidHs256Jwt`, `JwtTokenServiceTest.expiredTokenIsRejectedByTimestampValidator` |
| M09b | cấu hình mặc định 60 phút (yml) | bị bắt | 3 đỏ | `AppPropertiesBindingTest.jwtDefaultsMatchContract`, `LoginApiIntegrationTest.accessTokenIsAValidHs256Jwt` |
| M09c | expiresIn trong JSON lệch exp thật | bị bắt | 3 đỏ | `LoginApiIntegrationTest.loginWithUsernameSucceedsWithContractShape`, `JwtTokenServiceTest.issuesSignedTokenWithContractClaims` |
| M10 | bỏ lọc xóa mềm của User | bị bắt | 5 đỏ | `BaseEntityTest.markDeletedPersistsDeletedAt`, `LoginApiIntegrationTest.softDeletedAccountIs401` |
| M11 | bỏ kiểm DISABLED | bị bắt | 3 đỏ | `LoginApiIntegrationTest.disabledAccountIs401AndNeverUnlocks`, `LoginApiIntegrationTest.failuresNeverCreateRefreshTokensOrCookies` |
| M12 | ghi sự kiện cho user không tồn tại | bị bắt | 3 đỏ | `LoginApiIntegrationTest.failureRecordsOneEventAndUnknownIdentifiersLeaveNoTrace`, `LoginApiIntegrationTest.softDeletedAccountIs401` |
| M13 | sự kiện/bộ đếm thất bại rollback khi ném exception | bị bắt | 20 đỏ | `LoginApiIntegrationTest.corsAllowsCredentialsForConfiguredOriginOnly`, `LoginApiIntegrationTest.failureRecordsOneEventAndUnknownIdentifiersLeaveNoTrace` |
| M14a | ngưỡng khóa 6 lần (yml) | bị bắt | 9 đỏ | `AppPropertiesBindingTest.securityDefaultsMatchContract`, `LoginApiIntegrationTest.fiveFailuresLockTheAccountForFifteenMinutes` |
| M14b | thời gian khóa 30 phút (yml) | bị bắt | 2 đỏ | `AppPropertiesBindingTest.securityDefaultsMatchContract`, `LoginApiIntegrationTest.fiveFailuresLockTheAccountForFifteenMinutes` |
| M14c | refresh 14 ngày (yml) | bị bắt | 3 đỏ | `AppPropertiesBindingTest.securityDefaultsMatchContract`, `LoginApiIntegrationTest.refreshCookieHasRequiredAttributes` |
| M15 | >= thành > ở recordFailedAttempt | bị bắt | 20 đỏ | `LoginApiIntegrationTest.fiveFailuresLockTheAccountForFifteenMinutes`, `LoginApiIntegrationTest.lockedAccountWithCorrectPasswordIs423` |
| M16 | mở khóa không reset bộ đếm | bị bắt | 4 đỏ | `LoginApiIntegrationTest.afterLockExpiresWrongPasswordRestartsCounterAtOne`, `UserLoginPolicyTest.counterRestartsFromOneAfterUnlock` |
| M17 | không ghi ACCOUNT_UNLOCKED | bị bắt | 5 đỏ | `LoginApiIntegrationTest.afterLockExpiresCorrectPasswordUnlocksAndLogsIn`, `LoginApiIntegrationTest.afterLockExpiresWrongPasswordRestartsCounterAtOne` |
| M18 | không ghi ACCOUNT_LOCKED | bị bắt | 5 đỏ | `LoginApiIntegrationTest.fiveFailuresLockTheAccountForFifteenMinutes`, `LoginApiIntegrationTest.lockedAccountWithCorrectPasswordIs423` |
| M19 | DISABLED tự mở khóa | bị bắt | 1 đỏ | `UserLoginPolicyTest.disabledNeverAutoUnlocks` |
| M20 | giới hạn 72 byte thành 100 | bị bắt | 6 đỏ | `LoginApiIntegrationTest.passwordOver72BytesIs400AndNeverTruncated`, `RegisterApiIntegrationTest.passwordRulesAreEnforced` |
| M21 | mật khẩu tối thiểu 8 thành 7 | bị bắt | 5 đỏ | `LoginApiIntegrationTest.validationFailuresNeverTouchCounterEventsOrBcrypt`, `RegisterApiIntegrationTest.passwordRulesAreEnforced` |
| M22 | lưu refresh token thô thay vì băm | bị bắt | 2 đỏ | `LoginApiIntegrationTest.successInsertsExactlyOneHashedRefreshTokenRow`, `RefreshTokenServiceTest.storesOnlyTheSha256WithConfiguredExpiry` |
| M23 | family_id dùng chung (hằng) | bị bắt | 3 đỏ | `LoginApiIntegrationTest.concurrentSuccessfulLoginsEachGetOwnRefreshToken`, `LoginApiIntegrationTest.eachLoginOpensANewFamily` |
| M24 | refresh token chỉ 16 byte (128 bit) | bị bắt | 2 đỏ | `LoginApiIntegrationTest.successInsertsExactlyOneHashedRefreshTokenRow`, `RefreshTokenServiceTest.rawTokenHasAtLeast256BitsAndIsCookieSafe` |
| M25a | sai issuer | bị bắt | 5 đỏ | `LoginApiIntegrationTest.accessTokenIsAValidHs256Jwt`, `JwtTokenServiceTest.containsOnlyContractClaims` |
| M25b | thiếu jti (dùng hằng) | bị bắt | 2 đỏ | `LoginApiIntegrationTest.accessTokenIsAValidHs256Jwt`, `JwtTokenServiceTest.jtiIsUniquePerToken` |
| M25c | roles và perms đảo | bị bắt | 3 đỏ | `LoginApiIntegrationTest.multipleRolesUnionPermissions`, `LoginApiIntegrationTest.rolesAndPermsComeFromTheDatabase` |
| M25d | thiếu audience | bị bắt | 2 đỏ | `LoginApiIntegrationTest.accessTokenIsAValidHs256Jwt`, `JwtTokenServiceTest.issuesSignedTokenWithContractClaims` |
| M25e | thiếu perms | bị bắt | 3 đỏ | `LoginApiIntegrationTest.multipleRolesUnionPermissions`, `LoginApiIntegrationTest.rolesAndPermsComeFromTheDatabase` |
| M26 | tắt allowCredentials | bị bắt | 1 đỏ | `LoginApiIntegrationTest.corsAllowsCredentialsForConfiguredOriginOnly` |
| M27 | mở /api/v1/auth/** cho mọi method | bị bắt | 7 đỏ | `LoginApiIntegrationTest.onlyPostLoginIsOpen`, `RegisterApiIntegrationTest.malformedRequestsUseEnvelope` |
| M28 | tin X-Forwarded-For | bị bắt | 2 đỏ | `LoginApiIntegrationTest.forgedForwardedForIsIgnored`, `RegisterApiIntegrationTest.forwardedHeadersAreIgnoredForTheEventIp` |
| M29 | không cắt user-agent | bị bắt | 3 đỏ | `LoginApiIntegrationTest.veryLongUserAgentIsTruncated`, `LoginWriterTest.truncatesClientDataAndKeepsMetadataClean` |
| M30 | metadata thiếu clientMessageId | bị bắt | 5 đỏ | `LoginApiIntegrationTest.successRecordsOneEventWithClientInfo`, `LoginWriterTest.correctPasswordSucceedsAndResetsCounter` |
| M31 | không dọn MDC userId | **LỌT** | 0 đỏ |  |
| M32 | toString LoginRequest in mật khẩu | bị bắt | 1 đỏ | `LoginRequestTest.toStringRevealsNothing` |
| M33 | tra identifier phân biệt hoa/thường | bị bắt | 3 đỏ | `LoginApiIntegrationTest.identifierIsCaseInsensitiveAndTrimmed`, `LoginApiIntegrationTest.registeredAccountCanLoginImmediately` |
| M34 | không ánh xạ lỗi hạ tầng thành 503 (chỉ giữ một loại) | bị bắt | 2 đỏ | `LoginApiIntegrationTest.infrastructureFailuresAre503Or500WithoutLeaks`, `AuthLoginServiceTest.temporaryDatabaseFailureBecomes503` |
| M35 | thành công không reset bộ đếm | bị bắt | 4 đỏ | `LoginApiIntegrationTest.successAfterFourFailuresResetsCounter`, `UserBehaviorTest.loginSuccessResetsCounters` |
| M36 | thành công không ghi last_login_at | bị bắt | 5 đỏ | `LoginApiIntegrationTest.afterLockExpiresCorrectPasswordUnlocksAndLogsIn`, `LoginApiIntegrationTest.successRecordsOneEventWithClientInfo` |
| M37 | khóa tay (LOCKED) không chặn đăng nhập | bị bắt | 3 đỏ | `LoginApiIntegrationTest.manuallyLockedAccountStaysLocked`, `UserLoginPolicyTest.isLockedOutCoversStatusLockedAndActiveLockWindow` |
| M38 | role xóa mềm vẫn vào token | vá hỏng (bỏ) |  |  |
| M38c | role xóa mềm vẫn vào token (bỏ lọc ở truy vấn roles VÀ @SQLRestriction của Role) | bị bắt | 3 đỏ | `LoginApiIntegrationTest.rolesAndPermsComeFromTheDatabase`, `LoginRepositoryTest.revokedMappingAndDeletedRoleAreExcluded` |
| M39 | user_role xóa mềm vẫn vào token | **LỌT** | 0 đỏ |  |
| M39c | user_role xóa mềm vẫn vào token (bỏ lọc ở truy vấn VÀ @SQLRestriction của UserRole) | bị bắt | 3 đỏ | `LoginRepositoryTest.revokedMappingAndDeletedRoleAreExcluded`, `SoftDeleteRestrictionTest.hidesSoftDeletedUserRoles` |
| M40 | identifier tối đa 256 | bị bắt | 2 đỏ | `LoginApiIntegrationTest.identifierLengthLimit`, `LoginRequestTest.identifierLengthLimitIs255CodePoints` |
| M41 | không cắt khoảng trắng identifier | bị bắt | 2 đỏ | `LoginApiIntegrationTest.identifierIsCaseInsensitiveAndTrimmed`, `LoginRequestTest.stripsIdentifierButNeverPassword` |
| M42 | BCrypt giả dùng cost thấp | bị bắt | 2 đỏ | `AuthLoginServiceTest.dummyHashIsComputedOnce`, `AuthLoginServiceTest.unknownIdentifierRunsDummyBcryptAndSameError` |
| M43 | login chạy trong transaction (BCrypt trong tx) | bị bắt | 15 đỏ | `LoginApiIntegrationTest.corsAllowsCredentialsForConfiguredOriginOnly`, `LoginApiIntegrationTest.disabledAccountIs401AndNeverUnlocks` |
| M44 | bỏ @Transactional của LoginWriter.apply | bị bắt | 37 đỏ | `LoginApiIntegrationTest.acceptHeaderIsIgnored`, `LoginApiIntegrationTest.afterLockExpiresCorrectPasswordUnlocksAndLogsIn` |
| M45 | LoginWriter dùng Instant.now() thay vì Clock | bị bắt | 9 đỏ | `LoginApiIntegrationTest.afterLockExpiresCorrectPasswordUnlocksAndLogsIn`, `LoginApiIntegrationTest.afterLockExpiresWrongPasswordRestartsCounterAtOne` |
| M46 | khóa tay trả 423 cả khi sai mật khẩu (bỏ passwordMatches ở reason) | **LỌT** | 0 đỏ |  |
| M47 | LOGIN_SUCCESS không ghi | bị bắt | 5 đỏ | `LoginApiIntegrationTest.afterLockExpiresCorrectPasswordUnlocksAndLogsIn`, `LoginApiIntegrationTest.concurrentRequestsAtExpiryUnlockExactlyOnce` |
| M48 | LOGIN_FAILED (sai mật khẩu) không ghi | bị bắt | 12 đỏ | `LoginApiIntegrationTest.failureRecordsOneEventAndUnknownIdentifiersLeaveNoTrace`, `LoginApiIntegrationTest.fiveFailuresLockTheAccountForFifteenMinutes` |
| M49 | ACCOUNT_LOCKED ghi trùng (hai lần) | bị bắt | 5 đỏ | `LoginApiIntegrationTest.fiveFailuresLockTheAccountForFifteenMinutes`, `LoginApiIntegrationTest.lockedAccountWithCorrectPasswordIs423` |
| M50 | refresh token cấp cả khi thất bại: token phát trước kiểm mật khẩu | bị bắt | 13 đỏ | `LoginApiIntegrationTest.concurrentSuccessfulLoginsEachGetOwnRefreshToken`, `LoginApiIntegrationTest.eachLoginOpensANewFamily` |
| M51 | token_hash chỉ 63 ký tự | bị bắt | 2 đỏ | `LoginApiIntegrationTest.successInsertsExactlyOneHashedRefreshTokenRow`, `RefreshTokenServiceTest.storesOnlyTheSha256WithConfiguredExpiry` |
| M52 | thông điệp 401 khác nhau cho DISABLED (lộ trạng thái) | bị bắt | 2 đỏ | `LoginApiIntegrationTest.disabledAccountIs401AndNeverUnlocks`, `LoginWriterTest.disabledIsAlways401AndNeverUnlocks` |
| M53 | permission xóa mềm vẫn vào token (bỏ lọc ở truy vấn perms VÀ @SQLRestriction của Permission) | bị bắt | 3 đỏ | `LoginApiIntegrationTest.rolesAndPermsComeFromTheDatabase`, `IdentityRepositoryTest.softDeletedPermissionIsExcluded` |
| M54 | role_permission xóa mềm vẫn vào token (bỏ lọc ở truy vấn perms VÀ @SQLRestriction của RolePermission) | bị bắt | 2 đỏ | `IdentityRepositoryTest.revokedRolePermissionIsExcluded`, `SoftDeleteRestrictionTest.hidesSoftDeletedRolePermissions` |
| M55 | roles lấy cả role của user_role xóa mềm: bỏ ur.deletedAt ở truy vấn PERMS và UserRole restriction | bị bắt | 3 đỏ | `IdentityRepositoryTest.revokedUserRoleContributesNoPermissions`, `SoftDeleteRestrictionTest.hidesSoftDeletedUserRoles` |
| M56 | BCrypt giả: so với chuỗi cố định thay vì chạy matches (bỏ lời gọi nhưng giữ dòng) | bị bắt | 2 đỏ | `LoginApiIntegrationTest.unknownUserStillRunsOneBcryptAndTimingIsSimilar`, `AuthLoginServiceTest.unknownIdentifierRunsDummyBcryptAndSameError` |

## 6. Phát hiện (đề nghị PM ghi nhận; không đổi verdict)
| ID | Mức | Nội dung | Gợi ý |
|---|---|---|---|
| F-1 | **P2** (test) | **Không test nào chặn việc quên dọn MDC `userId`** (M31 lọt). Mã hiện đúng, nhưng chỉ một dòng `finally` giữ cho `userId` của người trước không xuất hiện trên log của người sau cùng luồng Tomcat; mất dòng đó là rò rỉ danh tính xuyên request mà 870 test không thấy. Đã chứng minh bằng bản sao (`m31-mdc-leak-proof.txt`) | thêm test: gọi login thành công rồi một request khác trên cùng luồng (Tomcat 1 luồng hoặc gọi trực tiếp controller) và khẳng định `userId` không còn trong `ThreadContext`/log của request sau; hoặc để `CorrelationFilter` dọn cả `userId` ở `finally` (hai lớp) |
| F-2 | P3 (test) | Không test khẳng định `metadata.reason = BAD_PASSWORD` cho `LOGIN_FAILED` khi tài khoản đang khóa và sai mật khẩu (M46 lọt); TC-22 chỉ kiểm bộ đếm/`locked_until` và có sự kiện | thêm assert reason ở `lockedAccountWithWrongPasswordIs401WithoutExtendingLock` / `LoginWriterTest` |
| F-3 | P3 (hành vi) | "Không phân biệt hoa/thường" dùng `lower()` của Postgres nên `ALİCE` (U+0130) và `Kate` (U+212A Kelvin) khớp `alice`/`kate` (QA-02). Không phải lỗ hổng xác thực (vẫn cần mật khẩu, vẫn cùng một bộ đếm khóa) nhưng identifier có nhiều cách viết cho một tài khoản; nên đồng bộ với quy tắc đăng ký (cũng `lower()`) và ghi vào tài liệu | ghi chú vào ADR/api-design; hoặc chuẩn hóa NFKC + `lower(Locale.ROOT)` ở cả hai nơi nếu Owner muốn chặt |
| F-4 | P3 (tài liệu) | TC-03/TC-06 viết "400 `IDENTIFIER_INVALID`/`PASSWORD_INVALID`"; client thật chỉ thấy `VALIDATION_ERROR` + `details.<trường>` là câu tiếng Việt (mã trường là mã thông điệp nội bộ, giống `register`). ADR 0019 điểm 7 gọi chúng là "mã trường". QA đọc theo ADR (thắng), nên PASS | BA sửa wording TC-03/06 hoặc ADR nói rõ "mã thông điệp nội bộ, không xuất ra JSON" |
| F-5 | P3 (quan sát) | Dòng log truy cập của chính request đăng nhập thành công (`... -> 200 in N ms`) **không** có hậu tố `userId`, vì controller dọn MDC trước khi `CorrelationFilter` ghi dòng này; chỉ dòng `Đăng nhập thành công` có. Khớp tài liệu ("dòng sau xác thực trong request") nhưng khó truy vết hơn mong đợi | cân nhắc để filter đọc `userId` trước khi dọn (liên quan F-1) hoặc ghi rõ trong README |
| F-6 | P3 (Javadoc) | 3 constructor `private` của lớp tiện ích không có Javadoc: `ColumnText()` (mới), `RealHttp()`, `TestClientMessageId()` (cũ). Phần còn lại đạt (mục 7) | thêm một dòng Javadoc tiếng Việt |
| F-7 | Thông tin | DB mất kết nối: phản hồi 503 đến sau **30 s** (Hikari `connectionTimeout` mặc định), request treo 30 s thay vì thất bại nhanh. Không phải lỗi hợp đồng | cân nhắc `connection-timeout` ngắn hơn khi có rate limiting / Nginx |

Ghi chú không-phải-lỗi: `Set-Cookie` có thêm thuộc tính `Expires` (do `ResponseCookie`), vô hại; origin lạ trên `POST /auth/login` bị Spring `CorsFilter` trả **403** thân thô "Invalid CORS request" trước khi vào ứng dụng (đã ghi trong api-design, giống `register`).

## 7. Javadoc tiếng Việt và migration
- **Javadoc:** script `helper-javadoc.py` quét 40 file Java mới/đổi trong `backend/src` (kể cả `support/` của test): 340 khai báo (lớp, record, hàm, constructor) ở cấp thành viên, đọc tay các nghi vấn. Mọi khai báo viết tay có Javadoc tiếng Việt, ngoại lệ **3 constructor `private` rỗng** của lớp tiện ích (F-6). Hai báo "thiếu" cho `AppPropertiesBindingTest` và `LoginCookieSecureIntegrationTest` là dương tính giả (Javadoc có, annotation nhiều dòng chặn bộ quét). Năm Javadoc không có dấu tiếng Việt: bốn cái `{@inheritDoc}` (`JwtSecretGuard`, `IdentifierValidator`, `MutableClock.getZone/instant`, hợp lệ) và `body(...)` ở `LoginApiIntegrationTest` ("Body JSON ...", thuật ngữ kỹ thuật) — chấp nhận. Evidence `javadoc-scan.txt`, `javadoc-scan-deep.txt`.
- **Migration:** `git diff -- backend/src/main/resources/db/migration` = **0 byte**; `git status` các file này sạch (V1-V4 đã commit, không file mới). Không có migration mới (khớp ticket).

## 8. Ổn định test (`clean verify` ×3) — PASS
- Lần 1/2/3: `Tests run: 870, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`, 55,4 / 59,1 / 59,2 s (`mvn-verify-3runs.txt`). Số test theo lớp **giống nhau** cả ba lần; **0 lỗi chập chờn**, 0 `flaky`/`rerun`. `LoginApiIntegrationTest` 49, `LoginWriterTest` 15, `LoginRequestTest` 14, ..., `RegisterApiIntegrationTest` 139, `CorrelationHeadersHttpTest` 95, `AcceptHeaderRealHttpTest` 71 (không còn lỗi "Proxy 403" của 0029).
- Mutation chạy 74 lần `test` (870 test mỗi lần, 3 bản sao song song, kèm 2 lần chạy ứng dụng thật cùng lúc): ở các biến thể **bị đỏ** chỉ có đúng các test liên quan đỏ; ở các biến thể lọt mọi test xanh, không thấy chập chờn nào do tải song song.
- Test đồng thời qua HTTP thật của chính QA (mục TC-40/41) lặp 10 vòng, kết quả ổn định.

## 9. Not verified
- Đúng micro-giây `locked_until = now` qua HTTP (TC-26): chỉ bằng test đơn vị + mutation (không ép được đồng hồ ứng dụng).
- Phía browser thật / frontend (`credentials: "include"`), cookie thực sự được trình duyệt lưu và gửi lại (không có `refresh`/`logout` ở slice này).
- Xác minh access token ở request khác (lát 4), thu hồi, xoay vòng refresh token (lát 6): ngoài phạm vi.
- Rate limiting (tách ticket), `X-Forwarded-For` qua proxy tin cậy (Nginx/`ops`), HTTPS thật (chỉ thử cờ `Secure` bằng cấu hình trên cổng HTTP).
- Tải lớn (> 30 request song song), thời gian dài (soak), nhiều instance cùng một DB, bộ đếm khi đồng hồ lệch giữa instance; Postgres khác 16, locale DB khác (ảnh hưởng `lower()` — F-3).
- Hành vi khi `CORS_ALLOWED_ORIGINS` có nhiều origin hoặc rỗng.
- Dọn dẹp dữ liệu cũ: `refresh_tokens` hết hạn không bị xóa (chưa có job, ngoài phạm vi).
- Windows/Linux (chỉ macOS, JDK 21.0.13).

## 10. Số liệu và dọn dẹp
- Đếm: **52 passed / 0 failed / 0 blocked** (TC) · UC 5/5 · QA-NN 16/16 · mutation 70/74 bị bắt (2 lọt thật, 1 tương đương, 1 vá hỏng).
- Cuối cùng trong DB tạm: 18 user, `ACCOUNT_LOCKED` 7, `ACCOUNT_UNLOCKED` 7, `LOGIN_FAILED` 111, `LOGIN_SUCCESS` 77 (`tc52-consistency.txt`).
- Dọn: container `qa-pg-0031` và `qa-pg-0031b` đã xóa; mọi tiến trình `java`/`domut`/`mvnw` của QA đã dừng; cổng 8081/8082/55431 không còn lắng nghe; không để lại file trong `backend/`/`frontend/`/`infrastructure/` ngoài `backend/target/` (đầu ra build của `clean verify`, đã được `.gitignore`). Scratchpad (bản sao, jar, log thô, log mutation) nằm ngoài repo.
