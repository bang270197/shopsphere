# QA report — Ticket 0041: `PATCH /api/v1/users/{id}` v2.0

**Ticket:** [backlog/0041-identity-update-user-api-v2.md](../../backlog/0041-identity-update-user-api-v2.md) · **Use case:** [use-case.md](use-case.md) · **Test cases:** [test-cases.md](test-cases.md) (UV-01..29) · **Hợp đồng:** [design-update-user.md](../../decisions/design-update-user.md) v2.0 + [ADR 0027](../../decisions/0027-update-user-api-v2-contract.md) · **Nền:** [0040 qa-report](../backlog-0040-identity-update-user/qa-report.md)

**Verdict:** PASS

**Date:** 2026-12-29 · **Người kiểm:** `qa` (độc lập, black-box; không sửa mã sản phẩm, không dùng lệnh git ghi)

**Môi trường:** bản sao rsync của `backend/` ở scratchpad (không build trong `backend/`) · Java 21 · app profile `dev` chạy từ jar, cổng 18087, trên Postgres 16-alpine thật (container `qaq41-pg`, cổng 55451, Flyway V1–V4 tự chạy) · token HS256 tự ký bằng khóa dev (`<redacted-local-dev-secret>`) với claim `roles`/`perms` · refresh token ACTIVE chèn thật vào `identity.refresh_tokens` (lưu băm SHA-256) · chỉ dữ liệu giả · `DOCKER_HOST=unix://$HOME/.kiri/run/docker.sock`. Đã dọn: container `qaq41-pg`, mọi tiến trình app (18087, 18088) và thư mục jar đột biến; không đụng java cổng 18081 (pid 9177) hay java của VS Code.

**Counts (TC của BA, UV-01..29):** 29 passed / 0 failed / 0 blocked. **QA-NN bổ sung:** 7 passed / 0 failed. **Hồi quy UU của 0040:** xem mục 4 (không có lỗi sản phẩm). **Đột biến:** 25 mutant chạy bộ test của dev: 24 killed + 1 lỗi biên dịch (N06) được black-box giết; black-box: 12 mutant, 12 killed (1 mutant, N07, chỉ bị giết sau khi tôi thêm ca QA-07), 0 sống sót.

## 1. Build: `sh ./mvnw -B clean verify` 3 lần liên tiếp (bản sao rsync)

| Lần | Kết quả | Tests | Thời gian |
|---|---|---|---|
| 1 | BUILD SUCCESS, exit 0 | 1518 run, 0 failures, 0 errors, 0 skipped | 02:01 |
| 2 | BUILD SUCCESS, exit 0 | 1518 / 0 / 0 / 0 | 02:01 |
| 3 | BUILD SUCCESS, exit 0 | 1518 / 0 / 0 / 0 | 02:00 |

Số khớp báo cáo dev (1518). ArchUnit xanh cả 3 lần: `ModuleBoundaryTest` 3, `ControllerRulesTest` 4, `LoggingRulesTest` 3, `UserHardDeleteRuleTest` 2. Evidence: `qa-evidence/clean-verify-summary.txt`, `clean-verify-exit-codes.txt`.

**V1–V4:** `git diff -- backend/src/main/resources/db` và `git status` trên thư mục đó đều rỗng (0 byte); commit gần nhất của thư mục vẫn là `5e1d2a2`; chỉ có `V1..V4`, không migration mới.

## 2. Kết quả TC của BA (HTTP thật)

Script: `qa-evidence/uv.py` (đầu ra `uv-output.txt`, 33 PASS / 0 FAIL), `tt.py`, `run3.py`, `run5.py`; mọi request/response ghi ở `all-responses.txt` (không có header Authorization).

| ID | Pri | Status | Evidence | Ghi chú |
|---|---|---|---|---|
| UV-01 | P0 | PASS | uv.py | đổi email: `200`, `data` đúng 6 khóa `id, username, email, status, updatedAt, revokedSessions`; `revokedSessions=0` (số nguyên); khóa gốc chỉ `success, data, timestamp`; 1 sự kiện `EMAIL_CHANGED` |
| UV-02 | P0 | PASS | uv.py | 5 response 200 (đổi email, khóa, mở, đổi username): không có `roles`, `createdAt`, `lastLoginAt`, `passwordChangedAt`, `password`, `hash`, `failed…`, `locked…`, `deletedAt`, `version`, token, `$2a`, `Bearer`; `Cache-Control: no-store` |
| UV-03 | P0 | PASS | uv.py | 3 token ACTIVE, `LOCKED`: `revokedSessions=3`, token 0 active / 3 revoked; sự kiện `ACCOUNT_LOCKED` có `source=ADMIN_MANUAL`, `revokedSessions=3` |
| UV-04 | P0 | PASS | uv.py | (a) 2 ACTIVE + 1 đã thu hồi → `DISABLED`: `2`; (b) 2 ACTIVE + 1 hết hạn chưa thu hồi: `2` (token hết hạn không đếm, không bị sửa) |
| UV-05 | P0 | PASS | uv.py | LOCKED không token → DISABLED: `0` |
| UV-06 | P0 | PASS | uv.py | 3 token, chỉ đổi username / email / cả hai / email + status giữ ACTIVE: `0`, token vẫn 3 ACTIVE |
| UV-07 | P0 | PASS | uv.py | LOCKED/DISABLED → ACTIVE (có và không có token lạc ACTIVE): `0`, token không bị thu hồi |
| UV-08 | P0 | PASS | uv.py | mọi giá trị = hiện tại (gồm `status`): `200`, `updatedAt` giữ `2026-12-20T10:00:00Z`, `revokedSessions=0`, 0 sự kiện, 3 token còn ACTIVE; user LOCKED có token lạc + `status=LOCKED`: no-op, token không bị thu hồi lại |
| UV-09 | P0 | PASS | uv.py | email + LOCKED, 2 token: `revokedSessions=2`, `updatedAt` mới, đủ 2 sự kiện (`EMAIL_CHANGED`, `ACCOUNT_LOCKED`) |
| UV-10 | P0 | PASS | uv.py | `{}` và `{ }`: `400 INVALID_REQUEST` |
| UV-11 | P0 | PASS | uv.py | không body, body rỗng, chỉ khoảng trắng/xuống dòng/tab: `400 INVALID_REQUEST`. Thêm: `[]`, `null`, JSON hỏng: `400 INVALID_REQUEST`, dữ liệu không đổi |
| UV-12 | P0 | PASS | all-responses.txt, grep | 0 trong 1840 response ghi lại chứa `EMPTY_UPDATE_REQUEST`; trong `backend/src` chỉ còn `UserUpdateErrorCodeTest` (test khẳng định mã đã bị bỏ); `ErrorCode` không còn. Còn xuất hiện chỉ trong tài liệu lịch sử (0040, ADR 0026/0027, ghi chú "đã bỏ" của 0041) |
| UV-13 | P0 | PASS | uv.py | `sub` = `{id}` + 11 dạng body (`{}`, rỗng, `FOO`, `roles`, `[]`, `null`, hỏng, email sai, hợp lệ, không body, lạ+hợp lệ): đều `403 SELF_UPDATE_NOT_ALLOWED`, dữ liệu không đổi |
| UV-14 | P0 | PASS | uv.py | UUID lạ (kể cả toàn 0, chữ hoa) + 10 dạng body sai: đều `404 USER_NOT_FOUND`, không echo id |
| UV-15 | P0 | PASS | uv.py | xóa mềm + 7 dạng body sai: `404 USER_NOT_FOUND`; dữ liệu/token nguyên vẹn |
| UV-16 | P0 | PASS | uv.py | user khác tồn tại + 15 body sai: đúng mã (`{}`/rỗng/không body/`null`/`[]`/hỏng → `INVALID_REQUEST`; `roles`, `password`, hợp lệ+trường lạ → `UNSUPPORTED_FIELD`; email sai/`null`, status `FOO`/số, username ngắn, atomic → `VALIDATION_ERROR`); dữ liệu, token, sự kiện không đổi |
| UV-17 | P0 | PASS | uv.py | 4 loại token thiếu quyền (CUSTOMER, chỉ `user:read`, CUSTOMER có `sub`=self, `perms` rỗng) × 7 tổ hợp (id `abc`/lạ/self/hợp lệ, body sai/hỏng/không body): 28/28 `403 FORBIDDEN` |
| UV-18 | P0 | PASS | uv.py | 7 id sai (`abc`, `123`, thiếu ký tự, không gạch, `%20`+uuid, uuid+`x`, chữ) × 5 body: 35/35 `400 INVALID_UUID` |
| UV-19 | P0 | PASS | uv.py | không token / rác / hết hạn / opaque 43 ký tự / sai chữ ký × 4 tổ hợp: `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE`, `INVALID_ACCESS_TOKEN`; dữ liệu không đổi |
| UV-20 | P1 | PASS | uv.py | `perms=[user:update]` với role STAFF, `roles=[]`, role CUSTOMER: đều `200` (chỉ kiểm permission) |
| UV-21 | P0 | PASS | uv.py | ADMIN A khóa ADMIN B có 4 token: `200`, `revokedSessions=4`, còn 1 ADMIN ACTIVE |
| UV-22 | P0 | PASS | uv.py | ADMIN cuối: `LOCKED`, `DISABLED`, và email+LOCKED: `409 LAST_ACTIVE_ADMIN_PROTECTED`; response không có `revokedSessions`; token vẫn ACTIVE, 0 sự kiện |
| UV-23 | P0 | PASS | uv.py | user 3 token, khóa song song bằng 2, 3, 8, 16 request (15 vòng mỗi mức) + 6 request trộn LOCKED/DISABLED + 8 request với 5 token cùng một family: mọi vòng đều tất cả `200`, **tổng `revokedSessions` = số token (3 hoặc 5)**, tổng `revokedSessions` trong metadata sự kiện cũng bằng số đó, token `0|n|n`. Phân bố: đúng một request mang `n`, các request còn lại `0` (`[0,0,0,0,3]`) |
| UV-24 | P1 | PASS | run3.py (ROUNDS=40) | cùng username 40/40 (`200`+`409`), cùng email 40/40, 6 song song cùng username 15/15; 2 ADMIN khóa nhau 40+40 (`LOCKED`, `DISABLED`): luôn `200`+`409 LAST_ACTIVE_ADMIN_PROTECTED`, còn 1 ADMIN; 3 ADMIN vòng tròn 40 vòng, 3 người gọi ngoài 40 vòng, 5 ADMIN × 10 luồng 20 vòng, trộn email/username/khóa 20 vòng: luôn ≥ 1 ADMIN ACTIVE, 0 lần `500` |
| UV-25 | P1 | PASS | tt.py | trigger Postgres làm lỗi: (a) chèn sự kiện, (b) cập nhật `refresh_tokens`, (c) cập nhật `users` — user có 3 token, PATCH khóa: `500` (không `200`, không `revokedSessions`, không lộ thông điệp trigger); hàng user nguyên vẹn, token `3|0|3`, 0 sự kiện; bỏ trigger thì chạy lại `200`, `revokedSessions=3` (UV-25d) |
| UV-26 | P1 | PASS | uv.py | `GET /users/{id}` sau PATCH: User Detail đầy đủ (9 khóa gồm `roles`, `createdAt`, `lastLoginAt`, `passwordChangedAt`), `updatedAt` khớp PATCH, không có `revokedSessions` |
| UV-27 | P1 | PASS | run5.py | 26/26: `GET /users` (401/403/200, lọc, `status` sai → 400), `GET /users/{id}` (200/400/404/xóa mềm 404/403/401), `POST/PUT/DELETE/PATCH /users` → 401/403/405 (`Allow: GET`); thứ tự 401 → 403 → 405 trên `/users/{id}` ở `run2.py` UU-47b: PASS |
| UV-28 | P1 | PASS | tt.py, quét log | bảng `user_security_events`: 807 hàng metadata không có `password`/`hash`/`bearer`/`eyJ`/`refresh`/`token`. Log ứng dụng (5944 dòng trong lần chạy lúc quét): 0 dòng chứa email giả; 47 dòng khớp `Bearer` chỉ là tên lớp `BearerAuthenticationFilter` và lý do từ chối (không có token); 4 dòng khớp `password` là tên cột trong câu SQL của lỗi do trigger tôi cố ý gây ra (không có giá trị). Email chỉ ở metadata audit. (Log lúc quét bị ghi đè khi tôi dựng lại ứng dụng sau đó nên không lưu tệp log; số liệu ghi tay từ lần quét.) |
| UV-29 | P1 | PASS | uv.py | thiếu `X-Client-Message-Id`: `400 CLIENT_MESSAGE_ID_INVALID` với token ADMIN, không token, CUSTOMER, token rác, và cả `id=abc` — trước 401/403/UUID |

## 3. Thứ tự lỗi (mục 4 của yêu cầu)

Thứ tự thực tế quan sát: `X-Client-Message-Id` 400 → 401 → 403 `FORBIDDEN` → (415 sai `Content-Type`) → `INVALID_UUID` → 404 → self 403 → validate body → (transaction) trùng 409 → ADMIN cuối 409 → ghi. Các tổ hợp bắt buộc đều khớp (UV-13..19): self + body sai → 403; id lạ + body sai → 404; id xóa mềm + body sai → 404; CUSTOMER + id lạ/`abc` + body sai → 403; `abc` + body sai → `INVALID_UUID`; body `{}`/rỗng/khoảng trắng/`[]`/JSON hỏng/`null` → đúng mã `INVALID_REQUEST`; `EMPTY_UPDATE_REQUEST` không còn ở response nào.

## 4. Hồi quy các ca UU của 0040 (`run1.py`, `run2.py`, `run5.py`, `run7.py`, đã chỉnh kỳ vọng sang v2)

`run1.py`: 50 PASS / 4 FAIL, cả 4 đều **không phải lỗi sản phẩm**:
- **UU-20:** script dùng nhầm email 255 ký tự làm mẫu "quá dài" (lỗi đã biết từ 0040); `run2.py` "UU-20 boundary rerun" PASS (255 → 200, 256 → 400).
- **UU-43:** bộ quét từ cấm khớp `session` (tên khóa `revokedSessions`) và `locked` (giá trị `LOCKED`) — dương tính giả do khóa mới; kiểm lại chính xác bằng UV-02 (PASS, whitelist 6 khóa).
- **UU-47:** script so `Allow == "GET, PATCH"`; thực tế `PATCH, GET` (cùng tập `{GET, PATCH}`), xem F1. Mã `405 METHOD_NOT_ALLOWED` đúng.
- **UU-47b:** kỳ vọng cũ trong `run1` sai (token chỉ `user:read` là 405); bản đã sửa trong `run2.py` UU-47b PASS (none 401, CUSTOMER 403, chỉ `user:update` 403, `user:read` 405, ADMIN 405).

Đúng thay thế: UU-15 → UV-10/11 (`INVALID_REQUEST`) PASS; UU-07 giữ nguyên (PASS) và UU-08 mở rộng (UV-13 PASS). Các ca 0040 kiểm `data` (UU-01..03, 12, 19, 26..28, 51, 43) PASS theo response gọn (đã bỏ kiểm `roles`). `run2.py`: UU-41, 42, 41b (rollback bằng trigger) PASS; UU-49 (`docker pause`) client hết thời gian 60 giây như F6 của 0040 và tôi dừng script ở đó, chuyển sang `docker stop` (F2). `run3.py`: 9/9 PASS (UV-24).

## 5. Thử phá bản sao (mutation)

Chạy trên bản sao riêng (bộ test dev: `UserUpdate*`, `UpdateUserRequestTest`, `LastAdminGuardTest`, `UserBehaviorTest`, `UserDetail*`, `SecurityEnvelopeTest`, `UserListSecurityTest`, `IdentityEnumTest`; 335 test mỗi lần) — `mut41.py`, `mutation-results.txt`. Rồi 12 mutant chạy black-box (build jar đột biến, chạy `uv.py` + `run3.py`/`lost.py` trên Postgres thật) — `mutjar.py`, `mutation-blackbox.txt`.

| Mutant | Dev test | Black-box |
|---|---|---|
| N01 bỏ `requireUpdatable` (validate body trước 404/self) | KILLED (4) | KILLED (UV-13, 14, 14b, 15) |
| N02 đảo thứ tự self/404 | KILLED (2) | — |
| N02b bỏ kiểm self trong `requireUpdatable` / N02c bỏ kiểm 404 / N02d thấy user xóa mềm | KILLED | — |
| N03 `revokedSessions` luôn 0 | KILLED (7) | KILLED (UV-03, 04, 09, 20, 21, 23…) |
| N04 đếm family thay vì token | KILLED (2) | KILLED (UV-23 một family nhiều token) |
| N05 đếm đôi (`×2`) / N05b `+1` | KILLED (7 / 8) | N05 KILLED |
| N06 trả thêm trường User Detail (`createdAt`) | lỗi biên dịch test (không phán xét được) | KILLED (UV-01, UV-02) |
| N07 bỏ khóa dòng (`findById` thay `FOR UPDATE`) | KILLED (18) | sống sót qua `uv.py` + `run3.py` (khóa advisory và `UPDATE … RETURNING` vẫn che), **KILLED bởi QA-07** (đua mất cập nhật email + username + khóa trên một user) |
| N08 bỏ advisory lock | KILLED (3) | KILLED (UU-38/38b/38c đua ADMIN) |
| N09 bỏ thu hồi token | KILLED (13) | KILLED |
| N10a/b bỏ reset lockout (đếm / `locked_until`) | KILLED | — |
| N11 trả lại `EMPTY_UPDATE_REQUEST` | KILLED (13) | KILLED (UV-10, 11, 11b, 16) |
| N12a bỏ `hasAuthority('user:update')` (cả hai lớp) / N12b chỉ SecurityConfig | KILLED (8 / 4) | KILLED (UV-17) |
| N12c chỉ bỏ `@PreAuthorize` của `requireUpdatable` | KILLED (1, test cấu trúc `requireUpdatableDeclaresPermission`) | tương đương black-box: `SecurityConfig` vẫn chặn trước (lớp phòng thủ thứ hai) |
| N12d đòi role ADMIN thay vì permission | KILLED (100) | — |
| N13 thu hồi/đếm cả token hết hạn | KILLED (1) | KILLED (UV-04b) |
| N14 thu hồi token khi chuyển sang ACTIVE / N15 no-op báo 1 / N16 mất `revokedSessions` ở metadata / N17 chỉ đổi username/email báo 1 | KILLED (1 / 3 / 2 / 3) | — |

Tổng: 25 mutant; 0 sống sót ở mức tổng hợp. **Mutant tương đương (black-box):** N12c. Ghi chú: bộ dev kill N07 bằng mock, còn black-box ban đầu của tôi bỏ sót nên đã thêm QA-07.

## 6. Ca bổ sung QA-NN (không đổi verdict)

| ID | Status | Ghi chú |
|---|---|---|
| QA-01 | PASS | TOCTOU: giữ `SELECT … FOR UPDATE` ở phiên khác, PATCH qua bước đọc không khóa rồi chờ khóa; phiên kia xóa mềm user và commit → PATCH ra `404 USER_NOT_FOUND`, 0 sự kiện, token vẫn ACTIVE |
| QA-02 | PASS | TOCTOU: phiên khác commit đã đặt `LOCKED` + thu hồi token; PATCH `status=LOCKED` thấy hàng mới dưới khóa → `200` no-op, `revokedSessions=0`, `updatedAt` của phiên kia, 0 sự kiện |
| QA-03 | PASS | body sai trong lúc dòng bị khóa: `400` sau 1,0 giây, không chờ khóa (body validate ở ngoài transaction) |
| QA-05 | PASS | 3 token ACTIVE cùng một family → `revokedSessions=3` (đếm token), metadata sự kiện cũng 3 |
| QA-06 | PASS | 2 family mỗi family 1 token → 2 |
| QA-07 | PASS | đua email + username + khóa trên một user, 40 vòng (một nửa có 3 token): luôn 3 × `200`, cả ba thay đổi đều ghi, đủ 3 sự kiện, tổng `revokedSessions` đúng (3 hoặc 0) |
| QA-08 | PASS | `docker stop` Postgres: PATCH trả `503 SERVICE_UNAVAILABLE` (không `500`, không lộ jdbc/host), sau khi khởi động lại DB PATCH `200` và thu hồi đúng 2 token (xem F2) |

Kiểm tay phụ (`run7.py`): body 1 MB, lồng sâu 5000, BOM (chấp nhận, `200`), UTF-8 hỏng, NUL, khóa trùng, `Username` khác hoa/thường, giá trị object/mảng/float, dữ liệu thừa, comment, nháy đơn, `NaN` → đều `400` đúng mã (`INVALID_REQUEST`/`UNSUPPORTED_FIELD`/`VALIDATION_ERROR`), không `500`; `perms` viết hoa/có khoảng trắng/ký tự đại diện → `403`; `sub` không phải UUID → `401`. Không đổi so với 0040.

## 7. Đánh giá hai điểm dev nêu

1. **`revokedSessions` đếm token (hàng), không đếm family.** Đúng với ADR 0027 điểm 1 ("số refresh token chuyển trạng thái") và với design 7.2 ("số session chuyển ACTIVE → REVOKED" nếu coi 1 token ACTIVE = 1 session). Quan sát: 3 token cùng family → `3` (QA-05); mỗi family 1 token → số family = số token. Hiện hai cách chỉ lệch khi một family có nhiều token ACTIVE cùng lúc; chưa có `/auth/refresh` (xoay token) nên chưa xảy ra trong luồng thật. Không phải lỗi. **Khuyến nghị:** khi làm refresh (xoay token đặt `revoked_at`/`replaced_by` cho token cũ) giữ bất biến "mỗi family đúng 1 token ACTIVE"; nếu thiết kế refresh cho phép nhiều token ACTIVE trong một family thì Owner cần quyết định lại "session" = family hay token và cập nhật ADR 0027 + `revokedSessions`. Test đua UV-23 (kể cả một family 5 token) khẳng định không đếm đôi theo cả hai cách.
2. **Bước tra user trước body là đọc không khóa (TOCTOU).** Chấp nhận được và quan sát đúng thiết kế: writer kiểm lại 404/self dưới `FOR UPDATE`. Xóa mềm giữa hai bước → 404 (QA-01); thay đổi đã commit giữa hai bước được thấy dưới khóa (QA-02); không có cửa sổ ghi sai. Khoảng hở còn lại chỉ ở thứ tự lỗi: nếu user bị xóa mềm sau bước đọc và body sai thì ra `400` thay vì `404` (người gọi cũng nhận được kết quả đúng ở lần gọi tiếp theo) — không ảnh hưởng dữ liệu. Chi phí thêm: một truy vấn đọc cho mỗi PATCH (kể cả body sai), và khi DB sập thì body sai cũng ra `503` (F2).

## 8. Phát hiện / ghi chú cho PM (không phải FAIL)

- **F1 — `Allow` của 405:** `PATCH, GET` (lần này) so với `GET, PATCH` (0040). `UserController` không đổi mapping; thứ tự trong header `Allow` không có ý nghĩa HTTP (cùng tập). Test của BA không nên đối chiếu chuỗi.
- **F2 — DB dừng:** `docker stop` Postgres → `503 SERVICE_UNAVAILABLE` sau ~30 giây chờ pool (Hikari), kể cả với body sai (vì bước đọc user đi trước body). ADR 0027 chấp nhận "500 thay vì 503 khi DB dừng"; thực tế tốt hơn (503). `docker pause` (TCP mở nhưng treo) làm request chờ quá 60 giây — cấu hình timeout hạ tầng, thông tin như F6 của 0040.
- **F3 — `415` đứng trước `INVALID_UUID`/404/self:** `Content-Type` khác JSON (`text/plain`) cho `415` với người gọi có `user:update` ở mọi tổ hợp id (kể cả `abc`, id lạ, self); CUSTOMER vẫn `403`, không token `401`. ADR 0027 điểm 3 không nêu `415` trong thứ tự; giữ như 0040 (UU-46).
- **F4 — dữ liệu cũ:** tài liệu 0040/ADR 0026 còn nhắc `EMPTY_UPDATE_REQUEST` (bản lịch sử, đúng ý định); mã nguồn không còn dùng.
- **F5 — token cũ:** token ADMIN còn hạn của user đã bị vô hiệu hóa vẫn gọi được PATCH tới `exp` (JWT không trạng thái, ADR 0024/0026 chấp nhận). Không đổi.
- **F6 — evidence:** `uv.py` dùng một số email cố định nên chỉ chạy lại được trên DB mới (container mới). Ghi `app.log` ở các lần chạy đầu bị ghi đè khi dựng lại ứng dụng nên không đính kèm.
- **Harness delta (gợi ý):** hướng dẫn test case nên ghi "so `Allow` theo tập, không theo chuỗi"; mutant "bỏ khóa dòng" chỉ bị black-box bắt bằng ca đua mất cập nhật (QA-07) — đưa vào bộ ca chuẩn cho mọi API ghi.

## 9. Not verified

- `429` (hoãn sang 0036, ngoài phạm vi).
- Thu hồi access token ngay (chủ ý chưa làm, ADR 0020/0024/0026); không có `/auth/refresh` nên "refresh bằng token cũ bị từ chối" kiểm bằng DB (`revoked_at` đặt), không bằng HTTP.
- Đăng nhập thật với CAPTCHA sau khi mở khóa (đã làm bằng mắt ở 0040; 0041 không đổi `activate()`, mutant N10a/b bị giết bằng test, mở khóa kiểm ở mức DB trong `uv.py`/`run1.py`).
- Mutant black-box cho N02*, N05b, N10*, N12d, N14..N17 (chỉ bị giết bởi bộ test của dev, chưa chạy black-box từng cái).
- Tải/hiệu năng; trình duyệt (không có frontend dùng API này).

## 10. Bằng chứng (`qa-evidence/`)

`uv.py`, `tt.py`, `lost.py`, `dbdown.py`, `q.py` (thư viện dùng chung, khóa đã ẩn) · các script hồi quy dùng lại từ 0040 đã chỉnh: `run1.py`, `run2.py`, `run3.py`, `run5.py`, `run7.py` · `mut41.py`, `mutjar.py` · đầu ra: `uv-output.txt`, `tt-output.txt`, `lost-output.txt`, `dbdown-output.txt`, `run1/2/3/5/7-output.txt`, `mutation-results.txt`, `mutation-blackbox.txt`, `clean-verify-summary.txt`, `clean-verify-exit-codes.txt`, `all-responses.txt`.
