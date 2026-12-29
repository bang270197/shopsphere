# API design — Identity: cập nhật user `PATCH /api/v1/users/{id}` v2.0 (java-api)

**Ticket:** [backlog/0041-identity-update-user-api-v2.md](../../backlog/0041-identity-update-user-api-v2.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-29 · **Version:** 2.0
**Thay một phần:** [api-design 0040](../backlog-0040-identity-update-user/api-design-java-api.md) (v1.0, giữ nguyên làm lịch sử). Hợp đồng: [design v2.0](../../decisions/design-update-user.md) + [ADR 0027](../../decisions/0027-update-user-api-v2-contract.md) (thắng khi mâu thuẫn); phần không nhắc ở đây giữ nguyên [ADR 0026](../../decisions/0026-update-user-api-contract.md) và api-design 0040.

## Compatibility — thay đổi so với v1.0
Không migration (V1–V4 nguyên vẹn). Ba thay đổi **`BREAKING` cho client của `PATCH`** (chưa có frontend dùng, ADR 0027 Consequences; Owner đã chốt 2026-12-29 nên không cần ký thêm):
1. **`BREAKING` response `200`:** `data` chỉ còn `{id, username, email, status, updatedAt, revokedSessions}`; bỏ `roles`, `createdAt`, `lastLoginAt`, `passwordChangedAt`. Thêm `revokedSessions` (số nguyên). `GET /users/{id}` **không đổi** (vẫn User Detail đầy đủ).
2. **`BREAKING` mã lỗi:** `{}` và không có body trả `400 INVALID_REQUEST`; `EMPTY_UPDATE_REQUEST` bị **xóa** khỏi `ErrorCode` (không nơi nào còn dùng). Thông điệp của `INVALID_REQUEST` được viết lại để bao cả body rỗng (mã giữ nguyên; thông điệp không phải hợp đồng).
3. **`BREAKING` thứ tự kiểm tra:** 401 → 403 `FORBIDDEN` → `INVALID_UUID` → `404` → `SELF_UPDATE_NOT_ALLOWED` → validate body → transaction (v1.0: body trước 404 và self). Hệ quả: body sai tới chính mình ra `403`, tới user không tồn tại ra `404`.
Không đổi: quyền (`user:update` theo claim `perms`, không kiểm thêm role ADMIN), `Cache-Control: no-store`, các mã 409, sự kiện bảo mật, khóa dòng/advisory, 503/500.

## Overview
`PATCH /api/v1/users/{id}` cho người có `user:update` sửa `username`, `email`, `status` của tài khoản khác. Việc ghi nằm trong **một transaction** ([`UserUpdateWriter`](../../../backend/src/main/java/com/shopsphere/identity/service/UserUpdateWriter.java)); hai bước kiểm tra đến trước body (tồn tại, tự cập nhật) nằm ở [`UserUpdateService.requireUpdatable`](../../../backend/src/main/java/com/shopsphere/identity/service/UserUpdateService.java), controller gọi nó ngay sau `StrictUuid.parse` và **trước** `UpdateUserRequest.parse`.

## Endpoints / operations

### `PATCH /api/v1/users/{id}`
- **Auth / permissions:** `Authorization: Bearer <access token>` có `perms` ∋ `user:update`; `X-Client-Message-Id` bắt buộc; `Content-Type: application/json` (khác → `415`). Người gọi từ `sub`.
- **Request:** như v1.0 (`username` `^[A-Za-z0-9_.]{4,50}$` đã trim; `email` hợp lệ ≤ 255 đã trim; `status` ∈ `ACTIVE|LOCKED|DISABLED`). Trường vắng = giữ nguyên; `null`/rỗng/sai kiểu → `VALIDATION_ERROR`; trường lạ → `UNSUPPORTED_FIELD` (không áp dụng trường hợp lệ đi kèm); **`{}`, không body, JSON hỏng, dữ liệu thừa, khóa trùng, mảng, giá trị rời → `INVALID_REQUEST`**.
  ```json
  {"username": "customer_new", "email": "new@example.com", "status": "LOCKED"}
  ```
- **Response `200`** (`Cache-Control: no-store`):
  ```json
  {"success": true, "data": {"id": "550e8400-e29b-41d4-a716-446655440000", "username": "customer_new", "email": "new@example.com", "status": "LOCKED", "updatedAt": "2026-12-29T09:30:00.123Z", "revokedSessions": 2}, "timestamp": "2026-12-29T09:30:00.130Z"}
  ```

| Trường | Kiểu | Ghi chú |
|---|---|---|
| `id` | UUID | user đích |
| `username`, `email`, `status` | string | giá trị hiện tại **sau** cập nhật (no-op thì giữ nguyên) |
| `updatedAt` | ISO-8601 UTC | no-op: giữ giá trị cũ |
| `revokedSessions` | số nguyên ≥ 0 | số refresh token chuyển từ còn hiệu lực sang thu hồi **trong chính request này**; `0` khi no-op, chỉ đổi username/email, mở khóa/kích hoạt, hoặc không còn token nào |

  Không bao giờ có `roles`, `createdAt`, `lastLoginAt`, `passwordChangedAt`, `passwordHash`, bộ đếm, `lockedUntil`, `deletedAt`, `version`, token. DTO: [`UserUpdateResponse`](../../../backend/src/main/java/com/shopsphere/identity/dto/UserUpdateResponse.java), ánh xạ bằng MapStruct [`UserUpdateMapper`](../../../backend/src/main/java/com/shopsphere/identity/mapper/UserUpdateMapper.java) (đích chỉ có sáu trường nên không lộ thêm).
- **Lỗi** (bao `{success:false, error:{code,message,details}, timestamp}`):

| Status | Mã | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai `X-Client-Message-Id` (trước 401) |
| 401 | `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE` | token thiếu/rác/hết hạn/sai loại |
| 403 | `FORBIDDEN` | thiếu `user:update` (trước mọi kiểm tra còn lại) |
| 400 | `INVALID_UUID` | `id` sai định dạng |
| 404 | `USER_NOT_FOUND` | không có hoặc đã xóa mềm |
| 403 | `SELF_UPDATE_NOT_ALLOWED` | `id` = `sub` (mọi body) |
| 400 | `INVALID_REQUEST` / `UNSUPPORTED_FIELD` / `VALIDATION_ERROR` | body (xem trên) |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type` không phải JSON |
| 409 | `USERNAME_ALREADY_EXISTS` / `EMAIL_ALREADY_EXISTS` / `LAST_ACTIVE_ADMIN_PROTECTED` | trùng (kể cả xóa mềm) / làm số ADMIN ACTIVE về 0 |
| 503 / 500 | `SERVICE_UNAVAILABLE` / `INTERNAL_SERVER_ERROR` | DB tạm thời không khả dụng (cả bước tra user đích) / lỗi khác |

  `429` hoãn (0036); `INVALID_STATUS_TRANSITION` khai báo, chưa dùng. Response lỗi không có `data` nên không có `revokedSessions`.
- **Thứ tự kiểm tra:** `CLIENT_MESSAGE_ID_INVALID` → 401 → 403 `FORBIDDEN` → `INVALID_UUID` → `USER_NOT_FOUND` → `SELF_UPDATE_NOT_ALLOWED` → validate body (`INVALID_REQUEST`/`UNSUPPORTED_FIELD`/`VALIDATION_ERROR`) → [transaction] khóa dòng → (kiểm lại 404, self) → no-op? → trùng → ADMIN cuối → ghi.
- **Idempotency / side effects:** như v1.0 (no-op khi giá trị chuẩn hóa bằng hiện tại: `200`, `updatedAt` giữ nguyên, không sự kiện, không thu hồi lại, `revokedSessions = 0`).
- **`revokedSessions` và đồng thời:** giá trị là kích thước kết quả của `UPDATE refresh_tokens SET revoked_at = :now WHERE user_id = :id AND revoked_at IS NULL AND expires_at > :now RETURNING family_id`, tức số **token** (hàng) vừa đổi trạng thái, không phải số family (v1.0 đếm family khác nhau trong metadata sự kiện; nay cả response và `metadata.revokedSessions` dùng số token). Hai request song song cùng khóa một user: request đến sau chờ khóa dòng, thấy `LOCKED` (no-op) và không chạy câu thu hồi, nên `0`; ngay cả khi nó chạy, `revoked_at IS NULL` ở READ COMMITTED không khớp dòng nào. Tổng không bao giờ vượt số token thật.

## Sequence diagram

### Luồng chính: ADMIN khóa user có 3 phiên
```mermaid
sequenceDiagram
  actor Adm as ADMIN
  participant F as Filters (Correlation, Bearer, SecurityConfig)
  participant C as UserController
  participant S as UserUpdateService
  participant W as UserUpdateWriter (@Transactional)
  participant G as LastAdminGuard
  participant D as Postgres
  Adm->>F: PATCH /api/v1/users/{id} {"status":"LOCKED"}
  F->>F: X-Client-Message-Id, JWT, perms có user:update (403 nếu thiếu)
  F->>C: authenticated (sub = actor)
  C->>C: StrictUuid.parse (400 INVALID_UUID)
  C->>S: requireUpdatable(actor, target)
  S->>D: SELECT user (chưa xóa mềm) — không khóa
  D-->>S: có (không có → 404 USER_NOT_FOUND)
  S->>S: actor = target? → 403 SELF_UPDATE_NOT_ALLOWED
  C->>C: UpdateUserRequest.parse (400 INVALID_REQUEST / UNSUPPORTED_FIELD / VALIDATION_ERROR)
  C->>S: update(actor, target, request, client)
  S->>W: update(...)
  W->>D: SELECT ... FOR UPDATE (user đích)
  W->>D: exists username/email trùng (loại trừ chính user)
  W->>G: requireAnotherActiveAdmin(target) (chỉ khi ADMIN ACTIVE rời ACTIVE)
  G->>D: pg_advisory_xact_lock + count ADMIN ACTIVE khác
  W->>D: UPDATE users (status = LOCKED, locked_until = NULL), flush
  W->>D: UPDATE refresh_tokens SET revoked_at ... RETURNING family_id
  D-->>W: 3 dòng => n = 3
  W->>D: INSERT user_security_events (ACCOUNT_LOCKED, revokedSessions = 3)
  W->>D: COMMIT
  W-->>C: UserUpdateResponse(..., revokedSessions = 3)
  C-->>Adm: 200 {success:true,data:{id,username,email,status,updatedAt,revokedSessions:3}} no-store
  Note over W,D: lỗi ở bất kỳ bước nào => ROLLBACK cả user, token, sự kiện
```

### Thứ tự: body sai ra mã nào
```mermaid
sequenceDiagram
  actor Adm as ADMIN (user:update)
  participant C as UserController
  participant S as UserUpdateService
  participant D as Postgres
  Adm->>C: PATCH /users/{self} body {}
  C->>S: requireUpdatable(self, self)
  S->>D: user tồn tại
  S-->>Adm: 403 SELF_UPDATE_NOT_ALLOWED (body chưa được đọc)
  Adm->>C: PATCH /users/{id lạ} body {"status":"FOO"}
  C->>S: requireUpdatable
  S->>D: không có dòng
  S-->>Adm: 404 USER_NOT_FOUND
  Adm->>C: PATCH /users/{user khác} body {}
  C->>S: requireUpdatable (qua)
  C->>C: UpdateUserRequest.parse
  C-->>Adm: 400 INVALID_REQUEST
```

### Đua ghi (không đổi so với v1.0)
Hai ADMIN khóa nhau và hai request cùng username được tuần tự hóa bằng khóa advisory/unique index; xem sequence tương ứng ở [api-design 0040](../backlog-0040-identity-update-user/api-design-java-api.md#sequence-diagram). Bước tra user ở `requireUpdatable` không khóa nên không đổi thứ tự khóa (dòng đích trước, advisory sau).

## Data model
Không đổi so với v1.0 (không migration, không `erDiagram` mới). Khác biệt duy nhất ở dữ liệu ghi: `metadata.revokedSessions` của `ACCOUNT_LOCKED`/`ACCOUNT_DISABLED` nay là số **token** thu hồi (cùng giá trị với `data.revokedSessions`), không phải số family khác nhau.

## Error model
`EMPTY_UPDATE_REQUEST` bị xóa khỏi `ErrorCode` (`UserUpdateErrorCodeTest.emptyUpdateRequestCodeIsGone`); mọi nơi dùng nó nay dùng `INVALID_REQUEST`. Các mã còn lại của 0040 giữ nguyên (thứ tự enum không đổi nên mã mặc định của framework 400/403/409 không đổi).

## Third-party integrations
N/A.

## Traceability — use case → operation → test
`I` = `backend/src/test/java/com/shopsphere/identity/UserUpdateApiIntegrationTest.java` (HTTP thật, Postgres 16), `S` = `common/security/UserUpdateSecurityTest.java`, `R` = `identity/dto/UpdateUserRequestTest.java`, `W` = `identity/service/UserUpdateWriterTest.java`, `V` = `identity/service/UserUpdateServiceTest.java`, `E` = `common/error/UserUpdateErrorCodeTest.java`.

| TC | Use case | Test (`file:line`) | Kết quả |
|---|---|---|---|
| UV-01 | UC-1 | `I:240` adminChangesEmail (đúng 6 khóa, `revokedSessions=0`) · `S:242` successDataHasExactlySixKeys · `W:347` responseHasExactlySixComponents | pass |
| UV-02 | UC-1 | `I:240` (không `roles/createdAt/lastLoginAt/passwordChangedAt/hash/failed/locked/deleted/version/token`, `no-store`) · `I:1331` noSensitiveDataInAnyResponse | pass |
| UV-03 | UC-2 | `I:868` lockRevokesAllRefreshTokens (`revokedSessions=3`) · `W:219` | pass |
| UV-04 | UC-2 | `I:744` revokedSessionsCountsOnlyTokensRevokedByThisRequest · `W:334` | pass |
| UV-05 | UC-2 | `I:760` revokedSessionsIsZeroWhenNoTokensLeft | pass |
| UV-06 | UC-1 | `I:772` identityChangesDoNotRevokeSessions | pass |
| UV-07 | UC-3 | `I:785` activatingReportsZeroRevokedSessions | pass |
| UV-08 | UC-2 | `I:717` noOpKeepsUpdatedAtAndWritesNothing | pass |
| UV-09 | UC-2 | `I:798` emailChangePlusLockReportsRevokedSessions | pass |
| UV-10 | UC-6 | `I:605` badBodies (`{}`) · `R:101` · `S:193` | pass |
| UV-11 | UC-6 | `I:618` absentBodyIsInvalidRequest · `R:107` · `S:193` | pass |
| UV-12 | UC-6 | `E:26` emptyUpdateRequestCodeIsGone; `grep EMPTY_UPDATE_REQUEST` chỉ còn một chuỗi trong chính test này | pass |
| UV-13 | UC-5 | `I:548` selfUpdateComesBeforeBodyValidation · `S:216` · `V:106` | pass |
| UV-14 | UC-6 | `I:537` userLookupComesBeforeBodyValidation · `S:216` · `V:106` | pass |
| UV-15 | UC-6 | `I:537` (user xóa mềm + body sai) · `I:524` softDeletedUserIs404 | pass |
| UV-16 | UC-6 | `I:605` badBodiesAreRejectedAndNothingChanges · `S:234` validTargetWithBadBodyIs400 | pass |
| UV-17 | UC-6 | `I:568` forbiddenBeatsInvalidUuidAndBadBody · `I:423` · `S:153` | pass |
| UV-18 | UC-6 | `I:560` invalidUuidComesBeforeEverythingButAuth · `S:179` | pass |
| UV-19 | UC-6 | `I:377` missingTokenIs401 · `I:392` invalidExpiredAndWrongTypeTokens | pass |
| UV-20 | UC-1 | `I:578` permissionAloneIsEnoughNoAdminRoleRequired | pass |
| UV-21 | UC-4 | `I:1035` oneOfTwoAdminsCanBeLocked (`revokedSessions=1`) | pass |
| UV-22 | UC-4 | `I:813` lastAdminConflictRevokesNothingAndHasNoRevokedSessions · `I:1005` | pass |
| UV-23 | UC-2 | `I:830` parallelLocksCountEachRevokedTokenOnce (12 vòng, mỗi vòng `[0, 3]`) | pass |
| UV-24 | UC-1/4 | `I:1113`, `I:1140`, `I:1157` (cùng username/email), `I:1182`, `I:1207`, `I:1227` (hai ADMIN khóa nhau) | pass |
| UV-25 | UC-2 | `I:1248` eventWriteFailureRollsEverythingBack · `I:1267` tokenRevocationFailureRollsEverythingBack | pass |
| UV-26 | UC-1 | `I:240` (GET sau PATCH vẫn có `roles`, `createdAt`; trường chung khớp) | pass |
| UV-27 | — | hồi quy 0038/0039: `UserListSecurityTest`, `UserDetailSecurityTest`, `UserDetailApiIntegrationTest`, `UserListApiIntegrationTest` (trong `clean verify`) · `I:468` methodsAndPermissionsAreIndependent | pass |
| UV-28 | UC-1/2 | `I:1305` logsAndAuditAreClean; quét log ứng dụng thật (0 dòng email/token) | pass |
| UV-29 | UC-6 | `I:436` missingClientMessageIdIs400BeforeAuth | pass |
| (mới) | UC-6 | `V:106` requireUpdatableChecksExistenceThenSelf · `V:121` notFoundBeatsSelfUpdate · `V:130` 503 ở bước tra user · `V:139` quyền ở `requireUpdatable` | pass |

## Compatibility & migration
Không migration. Client của `PATCH` cần đổi: đọc `data` gọn (gọi `GET /users/{id}` nếu cần `roles`/mốc thời gian), xử lý `INVALID_REQUEST` thay cho `EMPTY_UPDATE_REQUEST`, và chấp nhận `403`/`404` thay cho `400` khi body sai tới chính mình/user không tồn tại. Rollback: hoàn nguyên commit của 0041 (không có thay đổi dữ liệu hay schema).

## Assumptions & open questions
1. Bước tra user trước body là đọc không khóa (`findByIdAndDeletedAtIsNull`); writer kiểm lại dưới `FOR UPDATE` nên user bị xóa giữa hai bước vẫn `404`, và không đổi thứ tự khóa.
2. `revokedSessions` đếm token, khác cách đếm family trong metadata sự kiện của 0040 (`HashSet` family): ADR 0027 điểm 1 và design 4.4/7.2 nói "số session/token chuyển trạng thái" nên chọn đếm token; nếu Owner muốn đếm family (đăng nhập = một phiên) cần quyết định riêng. Hiện mỗi lần đăng nhập tạo một family nên hai cách chỉ khác khi token được xoay vòng trong cùng family (rotation chưa có API).
3. Thông điệp `INVALID_REQUEST` viết lại để bao cả body rỗng; client không nên phụ thuộc thông điệp.
4. Mâu thuẫn cần Owner: không có. Còn mở từ 0040: đồng nhất quy tắc username với đăng ký (`CANDIDATES.md`), `429` (0036).

## Verification
Xem Outcome của ticket 0041: số test `clean verify` và các lần `curl` thật trên Postgres 16.
