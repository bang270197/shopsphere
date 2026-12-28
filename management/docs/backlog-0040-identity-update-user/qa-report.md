# QA report — Ticket 0040: API cập nhật user `PATCH /api/v1/users/{id}`

**Ticket:** [backlog/0040-identity-update-user-api.md](../../backlog/0040-identity-update-user-api.md) · **Use case:** [use-case.md](use-case.md) · **Test cases:** [test-cases.md](test-cases.md) (UU-01..54) · **Hợp đồng:** [design-update-user.md](../../decisions/design-update-user.md) + [ADR 0026](../../decisions/0026-update-user-api-contract.md)

**Verdict:** PASS

**Date:** 2026-12-28 · **Người kiểm:** `qa` (độc lập, black-box; không sửa mã sản phẩm, không dùng lệnh git ghi)

**Môi trường:** bản sao rsync của `backend/` (không build trong `backend/`) ở scratchpad · Java 21 · app profile `dev` chạy từ jar (`java -jar`) cổng 18085 trên Postgres 16-alpine thật (container `qa40-pg`, cổng 55441, Flyway V1–V4 tự chạy) · token tự ký HS256 bằng khóa dev (`<redacted-local-dev-secret>`) với claim `roles`/`perms` · refresh token thật (đăng nhập thật qua `/auth/login` giải CAPTCHA bằng mắt) và refresh token chèn DB (chuỗi opaque 43 ký tự, lưu băm SHA-256) · chỉ dữ liệu giả · `DOCKER_HOST=unix://$HOME/.kiri/run/docker.sock`. Đã dọn: container `qa40-pg`, tiến trình app và các jar đột biến; không đụng java cổng 18081; không đụng `decisions/design-change-password.md`.

**Counts (TC của BA):** 54 passed / 0 failed / 0 blocked (UU-01..54). **QA-NN bổ sung:** 12 passed / 0 failed (không đổi verdict). **Đột biến:** 44 mutant, 42 killed, 2 sống sót (1 mutant tương đương, 1 lỗ hổng test của dev, không phải lỗi sản phẩm).

## 1. Build: `sh ./mvnw -B clean verify` 3 lần liên tiếp (bản sao rsync)

| Lần | Kết quả | Tests | Thời gian |
|---|---|---|---|
| 1 | BUILD SUCCESS, exit 0 | 1497 run, 0 failures, 0 errors, 0 skipped | 01:55 |
| 2 | BUILD SUCCESS, exit 0 | 1497 / 0 / 0 / 0 | 01:49 |
| 3 | BUILD SUCCESS, exit 0 | 1497 / 0 / 0 / 0 | 01:54 |

ArchUnit và ranh giới module xanh cả 3 lần: `ModuleBoundaryTest` 3, `ControllerRulesTest` 4, `LoggingRulesTest` 3, `UserHardDeleteRuleTest` 2. Số khớp báo cáo của dev (1497). Evidence: `qa-evidence/clean-verify-run{1,2,3}-summary.txt`, `clean-verify-exit-codes.txt`.

**V1–V4:** `git diff -- backend/src/main/resources/db` rỗng (0 byte), `git status` trên thư mục đó rỗng; commit gần nhất của thư mục là `5e1d2a2` (không có migration mới).

## 2. Kết quả TC (HTTP thật)

Script: `qa-evidence/run1.py`, `run2.py`, `run3.py`, `cap.py` + một đoạn lệnh đăng nhập chạy tay (kết quả ở `run4-login-output.txt`; CAPTCHA đọc bằng mắt nên không đóng gói thành tập lệnh tự chạy), `run5.py`, `run7.py`; đầu ra cùng tên `*-output.txt`. Mỗi dòng PASS/FAIL của script ứng với một ID dưới đây (ID có hậu tố a/b/c là kiểm phụ của cùng TC).

| ID | Pri | Status | Evidence | Ghi chú |
|---|---|---|---|---|
| UU-01 | P0 | PASS | run1 | `200`, `no-store`, `updatedAt` tăng, 1 sự kiện `EMAIL_CHANGED`, `actor_user_id` = `sub` người gọi, metadata `before/after/source=ADMIN_MANUAL` |
| UU-02 | P0 | PASS | run1 | `USERNAME_CHANGED` |
| UU-03 | P0 | PASS | run1 | cả ba trường: 3 sự kiện (`USERNAME_CHANGED`, `EMAIL_CHANGED`, `ACCOUNT_LOCKED`) |
| UU-04 | P0 | PASS | run1 | `401 MISSING_ACCESS_TOKEN`, dữ liệu và sự kiện không đổi |
| UU-05 | P0 | PASS | run1 | rác `INVALID_ACCESS_TOKEN`; hết hạn `ACCESS_TOKEN_EXPIRED`; chuỗi opaque 43 ký tự (dạng refresh) `UNSUPPORTED_TOKEN_TYPE`; sai chữ ký `INVALID_ACCESS_TOKEN` |
| UU-06 | P0 | PASS | run1 | CUSTOMER và token chỉ `user:read`: `403 FORBIDDEN`, không lộ id |
| UU-07 | P0 | PASS | run1 | CUSTOMER với `id=abc`, id lạ, JSON hỏng, không body, `[]`, trường lạ: đều `403 FORBIDDEN` |
| UU-08 | P0 | PASS | run1 | `sub`=`{id}`: 4 dạng body (kể cả chỉ đổi email) đều `403 SELF_UPDATE_NOT_ALLOWED`, dữ liệu không đổi |
| UU-09 | P0 | PASS | run1 | `abc`, `123`, thiếu ký tự, không gạch, khoảng trắng đầu, đuôi `x`: `400 INVALID_UUID` |
| UU-10 | P0 | PASS | run1 | UUID ngẫu nhiên và UUID toàn 0: `404 USER_NOT_FOUND`, không echo id |
| UU-11 | P0 | PASS | run1 | xóa mềm: `404` cùng thông điệp với id ngẫu nhiên, dữ liệu nguyên vẹn |
| UU-12 | P0 | PASS | run1 | chỉ `email`: `username`, `status` giữ nguyên |
| UU-13 | P0 | PASS | run1 | `null` cho từng trường: `400 VALIDATION_ERROR`, `details` nêu tên trường |
| UU-14 | P0 | PASS | run1 | `""`, `"   "` cho email/username/status: `400 VALIDATION_ERROR` |
| UU-15 | P0 | PASS | run1 | `{}`, body rỗng, `  {}  `, `{ }\n`, không có body: `400 EMPTY_UPDATE_REQUEST` |
| UU-16 | P0 | PASS | run1 | `[]`, mảng object, JSON hỏng, thiếu `}`, dữ liệu thừa, chuỗi/số trần, khóa trùng: `400 INVALID_REQUEST`; `status:1`, `email:123`, `username:true`, mảng/object làm giá trị: `400 VALIDATION_ERROR` (đúng ADR 0026 điểm 7) |
| UU-17 | P0 | PASS | run1 | 15 tên trường lạ × 3 dạng = 45 tổ hợp, tất cả `400 UNSUPPORTED_FIELD`; không áp trường hợp lệ đi kèm; kể cả khác hoa/thường (`Email`, `STATUS`) |
| UU-18 | P0 | PASS | run1 | 3 ký tự, 51 ký tự, khoảng trắng trong, `a@b`, có dấu, `-`, NBSP, tab, full-width, Cyrillic, `+`, `/`: `400 VALIDATION_ERROR`, `details` nêu `username`, không echo giá trị; `"  abc "` trim thành 3 ký tự nên `400` |
| UU-19 | P0 | PASS | run1 | biên 4 và 50, `_` `.`, trim đầu/cuối: `200` |
| UU-20 | P0 | PASS | run1, run2 | định dạng sai (`bad`, `a@`, `@b.test`, khoảng trắng, `a@b`, dấu chấm cuối, `a..b`, `<a@b>`): `400`; 255 ký tự `200`; 256 ký tự `400`; trim `200`. Lưu ý: lần đầu script đánh dấu FAIL do chính script dùng nhầm email 255 ký tự làm mẫu "dài quá"; chạy lại đúng ở `run2` (`UU-20 boundary rerun`) PASS; không phải lỗi sản phẩm |
| UU-21 | P0 | PASS | run1 | `FOO`, `active`, `Active`, `DELETED`, `deleted_at`, rỗng, `"LOCKED "`, `UNLOCKED`: `400 VALIDATION_ERROR`; `deletedAt`: `400 UNSUPPORTED_FIELD` |
| UU-22 | P0 | PASS | run1 | atomic: 5 tổ hợp có trường hợp lệ kèm trường sai: không đổi gì, refresh token vẫn ACTIVE |
| UU-23 | P0 | PASS | run1 | `bob_01`, `BOB_01`, `Bob_01`, ` bob_01 `: `409 USERNAME_ALREADY_EXISTS` |
| UU-24 | P0 | PASS | run1 | `A@X.com`, `a@x.com`, `A@x.COM`: `409 EMAIL_ALREADY_EXISTS` |
| UU-25 | P0 | PASS | run1 | username và email của user xóa mềm: `409` |
| UU-26 | P0 | PASS | run1 | `Customer01q` → `customer01q` `200` + `USERNAME_CHANGED`; email đổi hoa/thường của chính mình `200` |
| UU-27 | P0 | PASS | run1 | no-op ba trường: `200`, `updatedAt` = `2026-12-20T10:00:00Z` không đổi, 0 sự kiện; cả khi gửi giá trị có khoảng trắng đầu/cuối (27b) |
| UU-28 | P0 | PASS | run1 | chỉ trường đổi có sự kiện (`EMAIL_CHANGED`); `updatedAt` tăng |
| UU-29 | P0 | PASS | run1 | 3 token ACTIVE → 0 ACTIVE, 3 có `revoked_at`; `ACCOUNT_LOCKED` có `source=ADMIN_MANUAL`, `revokedSessions: 3`, `before=ACTIVE`, `after=LOCKED` |
| UU-30 | P0 | PASS | run1 | `DISABLED`: token thu hồi hết, `ACCOUNT_DISABLED` |
| UU-31 | P0 | PASS | run1, run4 | LOCKED, `failed=5`, `locked_until` tương lai → `ACTIVE`: `failed_login_attempts=0`, `locked_until=NULL`, `ACCOUNT_ACTIVATED`. Đăng nhập thật: trước khi mở khóa `423 ACCOUNT_TEMPORARILY_LOCKED`, sau khi mở khóa `200` kèm refresh token |
| UU-32 | P0 | PASS | run1 | `DISABLED` + `failed=4` + `locked_until` → `ACTIVE`: reset như UU-31 |
| UU-33 | P0 | PASS | run1, run4 | khóa tay: `locked_until` NULL; user có `locked_until` quá khứ (còn sót) rồi bị khóa tay: `locked_until` bị xóa về NULL; đăng nhập thật bị từ chối `401 INVALID_CREDENTIALS` (không `423`), vẫn bị từ chối sau khi lùi `updated_at` 1 giờ; `failed_login_attempts` không bị tăng thêm. Đồng hồ không đẩy được thật: bằng chứng là `locked_until` NULL (không có mốc để tự mở). Khóa tự động có `locked_until` mà ADMIN đặt `LOCKED` lại: no-op, giữ mốc, không sự kiện (33b) |
| UU-34 | P0 | PASS | run1 | `LOCKED` → `DISABLED`: thu hồi 1 token còn lại, `ACCOUNT_DISABLED` |
| UU-35 | P1 | PASS | run1 | `DISABLED` → `LOCKED`: `locked_until` NULL, `ACCOUNT_LOCKED`, `revokedSessions: 0` |
| UU-36 | P0 | PASS | run1 | 1 ADMIN ACTIVE; người gọi là STAFF có `user:update`: `LOCKED`, `DISABLED`, và kết hợp `LOCKED`+email đều `409 LAST_ACTIVE_ADMIN_PROTECTED`, không đổi, 2 token vẫn ACTIVE. Kiểm phụ: ADMIN LOCKED/DISABLED khác không tính (36b/36c), mục tiêu không phải ADMIN không bị chặn (36d) |
| UU-37 | P0 | PASS | run1 | có 2 ADMIN ACTIVE: A khóa B `200` |
| UU-38 | P0 | PASS | run3 | xem mục 3 |
| UU-39 | P0 | PASS | run1 | ADMIN cuối chỉ đổi email/username (hoặc status giữ nguyên): `200`, `roles=["ADMIN"]` |
| UU-40 | P0 | PASS | run3 | xem mục 3 |
| UU-41 | P0 | PASS | run2 | phá thật bằng trigger Postgres ném lỗi khi INSERT vào `user_security_events` (chỉ trên DB thử): PATCH đổi email + khóa → `500 INTERNAL_SERVER_ERROR`; dòng user, token (2 ACTIVE), sự kiện (0) nguyên vẹn. Thân lỗi không lộ thông điệp nội bộ. Thêm: lỗi UPDATE `users` cũng rollback (41b); bỏ trigger thì chạy lại bình thường |
| UU-42 | P0 | PASS | run2 | trigger ném lỗi khi UPDATE `refresh_tokens`: `status=LOCKED` và `DISABLED`+email đều `500`, user nguyên vẹn, token 2 ACTIVE, 0 sự kiện |
| UU-43 | P0 | PASS | run1, run2 | 200 chỉ có đúng 9 khóa của `UserDetailResponse` (`id, username, email, status, roles, createdAt, updatedAt, lastLoginAt, passwordChangedAt`); quét 10 phản hồi (200 và lỗi): không có hash, `failed`, `deleted`, `version`, token, phiên, stack trace; email vừa gửi không bị echo trong lỗi; `Cache-Control` có `no-store` ở mọi phản hồi (lần quét từ khóa đầu báo FAIL giả vì khớp tên khóa `passwordChangedAt` và giá trị `LOCKED`; đã quét lại bằng danh sách khóa cho phép) |
| UU-44 | P0 | PASS | run6 | log ứng dụng 4198 dòng: 0 dòng chứa `Bearer`, JWT (`eyJ...`), email của bất kỳ user nào (0/334), mật khẩu thử, mã băm `$2a$`, khóa ký; không có username do QA đặt trong log (chỉ từ phổ biến như `support`, `system` trùng ngẫu nhiên với tên lớp/thông điệp). Từ `password`/`refresh_token` chỉ xuất hiện ở tên cột SQL trong stack trace của lỗi tôi gây ra có chủ đích. Bản ghi `user_security_events`: metadata chỉ có khóa `after, before, field, source, clientMessageId, revokedSessions, role, reason`; 0 lần `password`/`token`/`hash`/`bearer`; email chỉ ở `before/after` của `EMAIL_CHANGED` (đúng ADR 0026 điểm 10) |
| UU-45 | P1 | PASS | run1 | thiếu hoặc sai `X-Client-Message-Id`: `400 CLIENT_MESSAGE_ID_INVALID`, đến trước cả 401 |
| UU-46 | P1 | PASS | run1 | `text/plain`, `application/xml`, form, không Content-Type, `merge-patch+json`, `json-patch+json`: `415 UNSUPPORTED_MEDIA_TYPE`; `application/json; charset=utf-8` và `APPLICATION/JSON`: `200`. Thứ tự: không token + `text/plain` → `401`; CUSTOMER + `text/plain` → `403` (415 sau 401/403) |
| UU-47 | P1 | PASS | run1, run2, run5 | `PUT/POST/DELETE /users/{id}` với ADMIN: `405 METHOD_NOT_ALLOWED`, `Allow: GET, PATCH`. Thứ tự 401 → 403 → 405: không token `401`; CUSTOMER `403`; token chỉ `user:update` `403` (thiếu `user:read`); token có `user:read` `405`; ADMIN `405`. `GET /users/{id}` với `user:read` vẫn `200` |
| UU-48 | P1 | PASS | run1 | token chỉ `user:update`: `GET /users/{id}` `403 FORBIDDEN`, PATCH `200` (quyền độc lập) |
| UU-49 | P1 | PASS (ghi chú) | lệnh tay (`docker stop` Postgres; không lưu thành tệp, kết quả ghi lại ở đây) | dừng container Postgres thật rồi PATCH: `500 INTERNAL_SERVER_ERROR` (ADR 0026 điểm 12 chấp nhận 500 thay vì 503), phục hồi sau khi khởi động lại DB. `503` chỉ kiểm được bằng giả lập ở repository, đã chạy trong `clean verify`, tôi không tái hiện được black-box. Xem phát hiện F6 |
| UU-50 | P1 | PASS | build | ArchUnit, `ModuleBoundaryTest` và hồi quy 0038/0039 xanh trong 3 lần `clean verify`; hồi quy HTTP ở mục 6 |
| UU-51 | P1 | PASS | run1 | ADMIN (không phải cuối) đổi email/username: `200`, `roles=["ADMIN"]`; user hai vai trò ADMIN+CUSTOMER bị khóa khi còn ADMIN khác `200` |
| UU-52 | P1 | PASS | run1 | `ɑbcd`, `cаt_1` (Cyrillic), `ａｂｃｄ`, `user​1` (zero-width), `ÀBCD`, NBSP, NUL, xuống dòng, `!`: `400 VALIDATION_ERROR` |
| UU-53 | P1 | PASS (ghi nhận) | run1, run7 | token còn hạn của user vừa bị `DISABLED`: `GET /auth/me` → `403 ACCOUNT_NOT_ACTIVE` (đường `/auth/me` có tra DB). Token ADMIN của một ADMIN đã bị `DISABLED` vẫn gọi được PATCH `200` cho tới `exp` (không tra DB mỗi request theo ADR 0024/0026): xem F3 |
| UU-54 | P1 | PASS | run1 | token đã `revoked_at`; không có endpoint `/auth/refresh` nên kiểm ở DB: 0 ACTIVE, 3 đã thu hồi |

### Use case
UC-1 (đổi email/username), UC-2 (khóa/vô hiệu hóa), UC-3 (mở khóa), UC-4 (ADMIN cuối), UC-5 (tự cập nhật), UC-6 (thiếu quyền/token/header/định dạng) đều PASS qua các TC trên. UC-7 (hạ tầng lỗi): `500` khi DB dừng (chấp nhận theo ADR 0026 điểm 12), `503` chỉ kiểm bằng test của dev.

## 3. Đua ghi thật (nhiều request song song, hàng rào `threading.Barrier`)

Mỗi vòng: tạo dữ liệu mới, bắn các request cùng lúc qua HTTP thật, kiểm mã trả về, số bản ghi và bất biến ADMIN. File: `run3.py`, `run3-race-output.txt`.

| Kịch bản | Vòng | Kết quả |
|---|---|---|
| UU-40: hai user cùng đặt một username (khác hoa/thường giữa hai request) | 40 | 40/40: đúng một `200` và một `409 USERNAME_ALREADY_EXISTS`; đúng 1 dòng giữ username |
| UU-40: hai user cùng đặt một email | 40 | 40/40: một `200`, một `409 EMAIL_ALREADY_EXISTS` |
| UU-40b: 6 user cùng đặt một username | 15 | 15/15: đúng một `200`, năm `409` |
| UU-38: hai ADMIN khóa nhau (`LOCKED`) | 40 | 40/40: một `200`, một `409 LAST_ACTIVE_ADMIN_PROTECTED`, còn đúng 1 ADMIN ACTIVE |
| UU-38: hai ADMIN vô hiệu hóa nhau (`DISABLED`) | 40 | 40/40 như trên |
| UU-38b: 3 ADMIN khóa vòng tròn A→B, B→C, C→A | 40 | 40/40: hai `200`, một `409`, còn 1 ADMIN ACTIVE |
| UU-38c: 3 ADMIN bị 3 người gọi ngoài (có `user:update`) khóa/vô hiệu hóa cùng lúc | 40 | 40/40: hai `200`, một `409`, còn 1 ADMIN ACTIVE |
| UU-38d: 5 ADMIN, 10 luồng (mỗi ADMIN bị khóa bởi ADMIN kế và bị vô hiệu hóa bởi người ngoài) | 20 | 20/20: không `500`, luôn còn đúng 1 ADMIN ACTIVE (8 lần `200` mỗi vòng, phần còn lại `409`) |
| UU-38e: hỗn hợp đổi email/username/khóa trên 2 ADMIN | 20 | 20/20: không `500`, còn ≥ 1 ADMIN ACTIVE |

Không có `500` nào ở bất kỳ vòng nào. **Kiểm độ nhạy của bộ kiểm đua:** chạy cùng `run3.py` với jar đột biến bỏ `lockAdminInvariant` (M01), kết quả `run3-race-MUTANT-M01-output.txt`: UU-38 (cả `LOCKED` lẫn `DISABLED`), 38b, 38c, 38d đều FAIL ở **mọi** vòng, còn **0** ADMIN ACTIVE (cả hai/ba request đều `200`). Vậy bộ đua của tôi phát hiện được việc thiếu khóa, và bản thật thì qua.

## 4. Kiểm tay bổ sung

- **Khóa tay không tự mở:** xem UU-33. Có ghi đăng nhập thật bị từ chối (`401`), `locked_until` NULL, `failed_login_attempts` không đổi.
- **Mở khóa reset đếm:** xem UU-31/32 (đã đăng nhập lại thành công, refresh token mới được cấp, 1 token ACTIVE).
- **Thu hồi đủ:** user có 1 refresh token thật (từ đăng nhập) + token chèn DB: tất cả `revoked_at` khác NULL sau khi khóa; `revokedSessions` trong metadata khớp số họ token đã thu hồi (3, 1, 0 trong các ca).
- **Sự kiện audit:** `ACCOUNT_LOCKED` (`source=ADMIN_MANUAL`, `before/after`, `revokedSessions`), `ACCOUNT_DISABLED`, `ACCOUNT_ACTIVATED`, `USERNAME_CHANGED`, `EMAIL_CHANGED`, mỗi sự kiện có `actor_user_id` = người gọi và `user_id` = đích; không sự kiện khi no-op hoặc khi bị từ chối (400/403/404/409).
- **Log ứng dụng:** xem UU-44. Log dòng cập nhật chỉ có `targetId`, danh sách trường (`UpdateUserRequest[email]`, không giá trị) và trạng thái.

## 5. Thử phá bản sao (mutation)

Mỗi mutant áp lên một bản sao sạch rồi chạy 314 test liên quan (`UserUpdate*`, `UpdateUserRequestTest`, `LastAdminGuardTest`, `UserBehaviorTest`, `UserDetail*`, `SecurityEnvelopeTest`, `UserListSecurityTest`, `IdentityEnumTest`) với Postgres thật qua Testcontainers. Chi tiết từng dòng: `qa-evidence/mutation-results.txt`; script `mut.py`.

**44 mutant: 42 KILLED, 2 SURVIVED.**

| Nhóm yêu cầu | Mutant | Kết quả | Test giết |
|---|---|---|---|
| Bỏ advisory lock | M01 | KILLED | `LastAdminGuardTest.locksBeforeCounting`, 2 test đua ADMIN. Black-box: bộ đua của tôi cũng giết (mục 3) |
| Bỏ điều kiện đếm ADMIN | M02 (`==0`→`<0`), M02b (bỏ giới hạn đích là ADMIN), M02c (bỏ giới hạn đích đang ACTIVE), M27 (đếm cả ADMIN không ACTIVE), M28 (đếm cả đã xóa mềm), M29 (vai trò ADMIN đã xóa mềm), M30 (liên kết vai trò đã thu hồi), M31 (không loại đích) | KILLED cả 8 | `LastAdminGuardTest`, `UserUpdateWriterTest`, `UserUpdateApiIntegrationTest`, `UserUpdateRepositoryTest` |
| Bỏ thu hồi token | M03 (bỏ hẳn), M03b (chỉ thu hồi khi `LOCKED`) | KILLED | `lockRevokesAllRefreshTokens`, `disableRevokesTokens`... |
| Bỏ reset lockout | M04a (không reset đếm), M04b (không xóa `locked_until` khi mở), M04c (`lock()` không xóa `locked_until`) | KILLED | `UserBehaviorTest`, `activateAfterAutoLockResetsLockoutAndAllowsLogin` |
| Bỏ atomic validation | M05 (áp trường hợp lệ, bỏ trường sai), M05b (bỏ qua trường lạ khi có trường hợp lệ) | KILLED | `oneBadFieldRejectsTheWholeRequest`, `UpdateUserRequestTest.unsupportedFieldIsRejected` |
| Bỏ kiểm self-update | M06 | KILLED | `selfUpdateIsForbidden` |
| Đảo thứ tự 403/400/404 | M07b (400 trước 403), M07c (body trước UUID), M07d (409 trước self/no-op) | KILLED | `forbiddenComesBeforeEveryOtherCheck`, `malformedIdIs400BeforeBody`... |
| | **M07a (self-check trước 404)** | **SURVIVED** | Không test nào của dev giết. Xem F5. Tôi giết bằng black-box: actor có `sub` = id đích không tồn tại → bản thật trả `404 USER_NOT_FOUND`, mutant sẽ trả `403 SELF_UPDATE_NOT_ALLOWED` (QA-01) |
| Bỏ so sánh no-op (đổi `updatedAt`) | M08 (status), M08b (username/email), M08c (bỏ early return), M19 (so sánh không phân biệt hoa/thường) | KILLED | `noOpKeepsUpdatedAtAndWritesNothing`, `UserUpdateWriterTest.noOpWritesNothing`. M08c chỉ bị giết bởi test đơn vị (mock xác minh không ghi); ở mức HTTP hành vi gần như tương đương |
| Nới username regex | M09a (cho `-`), M09b (tối thiểu 3), M09c (cho Unicode), M09d (tối đa 51) | KILLED | `UpdateUserRequestTest.*`, `badBodiesAreRejectedAndNothingChanges` |
| Bỏ `hasAuthority('user:update')` | M10a (cả config lẫn `@PreAuthorize`), M10b (chỉ config), M10c (chỉ `@PreAuthorize`), M10d (đòi `user:read` thay vì `user:update`) | KILLED cả 4 | `forbiddenComesBeforeEveryOtherCheck`, `methodsAndPermissionsAreIndependent`, `UserUpdateServiceTest.preAuthorizeMatchesPermissionCode` |
| Cho phép trường lạ | M11 | KILLED (22 test) | |
| Bỏ no-store | **M12** | **SURVIVED, mutant tương đương** | Spring Security mặc định thêm `Cache-Control: no-cache, no-store, max-age=0, must-revalidate` cho mọi phản hồi, nên header vẫn chứa `no-store`. Tôi đã thấy giá trị mặc định đó trên mọi phản hồi lỗi (UU-43). Chỉ khác ở giá trị chính xác, không khác ở ngữ nghĩa. Cùng loại mutant tương đương như 0039 |
| Khác | M13 (trùng không tính xóa mềm; bị giết bởi `UserUpdateRepositoryTest.softDeletedStillBlocks`, còn ở HTTP chỉ mục V4 vẫn trả 409, tức cùng kết quả ngoài biên), M14 (bỏ dịch lỗi unique: bị giết bởi 2 test "cùng qua kiểm tra trước rồi chỉ mục quyết"), M15 (không loại trừ chính mình), M16 (mất `source`), M17 (không ghi sự kiện status), M18 (bỏ trim), M20 (nuốt lỗi ghi sự kiện: rollback test giết), M21 (bỏ `FOR UPDATE`), M22 (bỏ `@Transactional`, 43 test đỏ) | KILLED | |

Mutant tương đương ở mức hành vi ngoài M12: M13 (mức HTTP) do `@SQLRestriction`/chỉ mục V4 bù, nhưng test repository vẫn khóa hành vi đúng.

## 6. Hồi quy 0038 và 0039 (HTTP thật, `run5.py`, 26/26 PASS)

- `GET /users` (0038): không token `401`; CUSTOMER `403`; token chỉ `user:update` `403`; `user:read` `200` kèm `items` và `pagination`; lọc `status=LOCKED` chỉ trả LOCKED; `status=FOO` `400 VALIDATION_ERROR`.
- `GET /users/{id}` (0039): `200` (`roles` đúng, `no-store`), `abc` → `400 INVALID_UUID`, id lạ và user xóa mềm → `404`, CUSTOMER `403`, không token `401`.
- `/users` (tập hợp): `POST/PUT/DELETE/PATCH` → không token `401`, CUSTOMER `403`, ADMIN `405` với `Allow: GET` (PATCH chỉ có ở `/users/{id}`).
- `/users/{id}`: `POST/PUT/DELETE` → thứ tự `401` → `403` → `405` giữ nguyên (xem UU-47).

## 7. Hai điểm dev nêu, và `Allow` của 405

**(a) Username PATCH so với đăng ký (ghi nhận, Owner quyết).** Chạy cùng giá trị qua hai đường (`run5-regress-policy-output.txt`):

| username | PATCH | Đăng ký |
|---|---|---|
| `admin`, `root`, `system`, `support`, `Administrator` | `200` chấp nhận | `400 VALIDATION_ERROR` (tên dành riêng) |
| `_abc`, `____`, `....` | `200` chấp nhận | `400 VALIDATION_ERROR` (đăng ký đòi bắt đầu/kết thúc bằng chữ-số) |
| `abcd`, `0000`, `superuser` | `200` | định dạng hợp lệ (`409` vì đã có) |

Rủi ro: (1) một tài khoản (hoặc ADMIN bị chiếm token) có thể đổi tên người dùng thành `admin`, `root`, `support`, `system` để mạo danh hoặc để lừa người vận hành khi xem danh sách/audit; (2) tên đó sau đó không đăng ký được nữa (độc chiếm tên dành riêng); (3) hai đường dùng hai bộ luật, nên dữ liệu có thể lọt vào trạng thái mà đăng ký coi là không hợp lệ, và các tính năng sau này giả định username hợp lệ theo đăng ký (ví dụ đăng nhập theo `identifier`, hiển thị) có thể phát sinh biên. Khuyến nghị cho Owner: dùng chung một bộ luật (hoặc ít nhất áp danh sách tên dành riêng và luật đầu/cuối cho PATCH). Không phải lỗi so với hợp đồng hiện tại (design dùng regex `^[A-Za-z0-9_.]{4,50}$`), nên không tính FAIL.

**(b) Không có `429`.** Xác nhận: trong phiên kiểm tôi đã khóa/vô hiệu hóa hàng trăm tài khoản liên tiếp bằng một token ADMIN (DB ghi 286 `ACCOUNT_LOCKED` và 169 `ACCOUNT_DISABLED`) không bị giới hạn tần suất; token bị đánh cắp có thể khóa hàng loạt user cho tới khi ticket 0036 xong.

**`Allow` của 405:** `GET, PATCH` trên `/users/{id}` (cho `PUT`, `POST`, `DELETE`); `GET` trên `/users`. Đúng, nhất quán với việc có thêm handler PATCH.

## 8. QA-NN (bổ sung, không đổi verdict)

| ID | Status | Nội dung |
|---|---|---|
| QA-01 | PASS | actor có `sub` = id đích không tồn tại (cũng không có trong DB) → `404 USER_NOT_FOUND` (thứ tự 404 trước self của ADR 0026). Giết mutant M07a mà test của dev bỏ sót |
| QA-02 | PASS | Body biên (`run7`): 1MB, 5MB (`400 UNSUPPORTED_FIELD`), 30MB (`400 INVALID_REQUEST`, không treo), lồng 5000 cấp, UTF-8 hỏng, NUL, khóa trùng, khóa khác hoa/thường (`Username` → `UNSUPPORTED_FIELD`), nháy đơn, `NaN`, bình luận, chuỗi rác phía sau: toàn `400`, không `500`, dữ liệu không đổi. BOM đầu body được chấp nhận (`200`), vô hại |
| QA-03 | PASS | Query string `?email=...` và header `X-HTTP-Method-Override: DELETE` bị bỏ qua (chỉ body quyết định) |
| QA-04 | PASS | `perms` so khớp chính xác: `USER:UPDATE`, `user:update ` (có khoảng trắng), `user:*` → `403`; `sub` không phải UUID → `401 INVALID_ACCESS_TOKEN`. Quyền theo `perms`, không theo vai trò: CUSTOMER hoặc không vai trò nhưng có `user:update` → `200` (đúng thiết kế ADR 0024) |
| QA-05 | PASS | Biến thể đường dẫn: UUID viết hoa `200`, `%20`/`.json` hậu tố `400 INVALID_UUID` |
| QA-06 | PASS | Dừng DB giữa chừng: `500`, rồi `200` sau khi khởi động lại (không kẹt kết nối) |
| QA-07 | PASS | Không rò thông tin trong lỗi `500` (không tên bảng/SQL/`qa injected failure`) |
| QA-08 | PASS | Khóa tay rồi đăng nhập thật, đăng nhập lại sau "thời gian trôi": vẫn `401`; sau mở khóa đăng nhập thật `200` (đảo ngược được) |
| QA-09 | PASS | 3 ADMIN và 5 ADMIN trong đua: không có kết cục 0 ADMIN trong 120 vòng đua ADMIN (38/38b/38c x40, 38d và 38e x20) |
| QA-10 | PASS | Nhật ký `ERROR` của app chỉ có đúng các lỗi tôi gây ra có chủ đích (5 dòng `Lỗi không mong đợi` + 1 dòng rollback) |
| QA-11 | PASS | `updatedAt` tại no-op giữ nguyên đến từng micro giây của dữ liệu seed (`2026-12-20T10:00:00Z`) |
| QA-12 | PASS | Hồi quy 0038/0039 (26 kiểm tra) |

## 9. Phát hiện cho PM/Owner (không phải FAIL)

- **F1 (Owner quyết):** username qua PATCH nới hơn đăng ký: cho `admin`, `root`, `system`, `support`, `_abc`, `____`, `....` (xem mục 7a).
- **F2:** tên trường `details` là object `tên trường → thông điệp` (không phải mảng `{field, code, message}` của design 6.1); dev đã ghi là điểm lệch số 2 và ADR 0015. Ghi nhận, không đổi.
- **F3:** access token đã cấp vẫn dùng được tới `exp` (tối đa 15 phút) kể cả khi chủ token vừa bị `LOCKED`/`DISABLED` hoặc bị vô hiệu hóa quyền ADMIN. Tôi xác nhận một ADMIN đã `DISABLED` vẫn dùng token còn hạn để khóa user khác (`200`). Đúng theo ADR 0020/0024/0026 (đã ghi ở Consequences), nhưng kết hợp với việc không có `429` thì cửa sổ 15 phút là đáng chú ý.
- **F4:** đường dẫn sâu hơn không khớp mẫu (`/users/{id}/`, `/users/{id}/roles`, `;x=1`, `//users`) trả `401 UNAUTHORIZED` ngay cả với token ADMIN hợp lệ (cùng cho GET) do `denyAll` rơi vào entry point. Hành vi có từ 0039; mã `401` gây hiểu nhầm với người đã xác thực. Thấp.
- **F5:** lỗ hổng test: mutant M07a (self-check đứng trước 404) sống sót qua toàn bộ test của dev; black-box (QA-01) giết được. Đề nghị java-api thêm một test (actor `sub` = id đích không tồn tại → `404`).
- **F6:** `UU-49`: khi DB dừng, `500` (không `503`) theo ADR 0026 điểm 12. Khi DB bị `docker pause` (TCP mở nhưng không phản hồi) một request PATCH treo quá 60 giây (client của tôi hết thời gian chờ ở 60 giây); thuộc cấu hình timeout hạ tầng/Hikari, cùng với các endpoint trước. Thông tin.
- **F7:** khóa tay trả `401 INVALID_CREDENTIALS` (không `423`) khi đăng nhập (dev quyết 5; ADR 0019): người dùng bị khóa tay không biết lý do. Chủ ý, ghi nhận.
- **F8:** audit lưu email (before/after) trong `user_security_events.metadata` (ADR 0026 điểm 10): phù hợp thiết kế; lưu ý quyền truy cập bảng này và việc xóa/ẩn danh khi có yêu cầu xóa dữ liệu cá nhân.

## 10. Not verified

- `503 SERVICE_UNAVAILABLE` black-box (chỉ ra được `500` bằng cách dừng DB; `503` do giả lập repository nằm trong `clean verify`).
- Đồng hồ thật: không đợi 15 phút; kiểm "không tự mở" bằng `locked_until` NULL, trạng thái sau khi lùi `updated_at`, và đăng nhập bị từ chối.
- Không có endpoint `/auth/refresh` để thử đổi refresh token cũ lấy access token; kiểm ở mức DB (`revoked_at`).
- Quét log chỉ trên log của phiên chạy này (profile `dev`, mức `DEBUG` cho `com.shopsphere`), không phải log truy cập của proxy/Nginx (ngoài phạm vi).
- Không kiểm tải hay độ trễ.

## 11. Bằng chứng

`qa-evidence/`: `q.py` (thư viện gọi HTTP/SQL; khóa dev thay bằng `<redacted-local-dev-secret>`, chạy lại cần đặt biến `QA_SECRET` và `QA_PORT`), `run1.py`, `run2.py`, `run3.py`, `cap.py`, `run5.py`, `run7.py`, `mut.py` và các `*-output.txt`; `captcha-sample-solved-control.png` (CAPTCHA mẫu đã giải để đăng nhập thật); `mutation-results.txt`; `clean-verify-run{1,2,3}-summary.txt`; `app-log-ERROR-lines.txt`.
