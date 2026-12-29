> **Đã được thay một phần bởi [ticket 0041](../../backlog/0041-identity-update-user-api-v2.md) / [ADR 0027](../../decisions/0027-update-user-api-v2-contract.md) (2026-12-29).** Ba điểm dưới đây không còn đúng: (1) response `200` nay là `data{id, username, email, status, updatedAt, revokedSessions}` (không còn `roles`, `createdAt`, `lastLoginAt`, `passwordChangedAt`); (2) `{}`/không body là `400 INVALID_REQUEST`, mã `EMPTY_UPDATE_REQUEST` đã bị xóa; (3) thứ tự kiểm tra: 401 → 403 → `INVALID_UUID` → 404 → `SELF_UPDATE_NOT_ALLOWED` → validate body → transaction. Bản hiện hành: [api-design v2.0](../backlog-0041-identity-update-user-v2/api-design-java-api.md). Nội dung bên dưới giữ nguyên làm bản lịch sử v1.0.

# API design — Identity: cập nhật user `PATCH /api/v1/users/{id}` (java-api)

**Ticket:** [backlog/0040-identity-update-user-api.md](../../backlog/0040-identity-update-user-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-28
**Compatibility:** new endpoint (không migration, V1–V4 nguyên vẹn). Hợp đồng gốc: [design-update-user.md](../../decisions/design-update-user.md); chốt thêm ở [ADR 0026](../../decisions/0026-update-user-api-contract.md) (thắng khi mâu thuẫn). **Thay đổi hành vi có thể thấy được (không BREAKING cho client hiện có):** (1) `405 METHOD_NOT_ALLOWED` trên `/api/v1/users/{id}` nay có `Allow: GET, PATCH` (trước đây chỉ `GET`); (2) `PATCH /users/{id}` trước đây `405` cho người có `user:read`, nay cần `user:update` (thiếu thì `403`); (3) thêm 8 `ErrorCode` và 2 giá trị `SecurityEventType`; (4) `User.lock()` nay xóa `locked_until`. Không có BREAKING cần Owner ký.

## Overview
`PATCH /api/v1/users/{id}` cho người có quyền `user:update` (ADMIN theo RBAC baseline) sửa `username`, `email`, `status` của một tài khoản khác, phục vụ UC-1..UC-7 trong [use-case.md](use-case.md). Quyền kiểm bằng claim `perms` của access token, không tra DB mỗi request (ADR 0024 điểm 1, ADR 0026 điểm 3). Ghi trong **một transaction**: user + thu hồi refresh token + sự kiện bảo mật. Bất biến "luôn còn ≥ 1 ADMIN ACTIVE" bảo vệ bằng khóa advisory transaction.

## Endpoints / operations

### `PATCH /api/v1/users/{id}`
- **Purpose:** đổi `username`, `email` và/hoặc `status` của một user chưa xóa mềm.
- **Auth / permissions:** `Authorization: Bearer <access token>` hợp lệ **và** claim `perms` chứa `user:update` (độc lập với `user:read`). `X-Client-Message-Id` bắt buộc (như mọi `/api/**`). `Content-Type: application/json` (khác hoặc thiếu → `415 UNSUPPORTED_MEDIA_TYPE`). Người gọi lấy từ `sub`, **không** nhận từ body.
- **Request:** path `id` UUID 8-4-4-4-12 hex ASCII (hoa/thường đều được). Body JSON object có ít nhất một trong:

| Trường | Kiểu | Quy tắc |
|---|---|---|
| `username` | string | cắt khoảng trắng hai đầu; `^[A-Za-z0-9_.]{4,50}$` (chỉ ASCII); duy nhất không phân biệt hoa/thường, tính cả user đã xóa mềm, loại trừ chính user; lưu đúng cách viết người gọi gõ |
| `email` | string | cắt khoảng trắng hai đầu; hợp lệ (cùng quy tắc chặt với đăng ký), ≤ 255; duy nhất như `username` |
| `status` | string | đúng một trong `ACTIVE`, `LOCKED`, `DISABLED` (chữ hoa, không cắt khoảng trắng); `DELETED`, `deleted_at` không được chấp nhận |

  Trường vắng = giữ nguyên. `null`, chuỗi rỗng/toàn khoảng trắng, kiểu sai (số, boolean, object, mảng cho trường chuỗi) → `VALIDATION_ERROR`. `{}`, body rỗng hoặc chỉ khoảng trắng → `EMPTY_UPDATE_REQUEST`. JSON hỏng, dữ liệu thừa sau JSON, khóa trùng, mảng hoặc giá trị rời (`"x"`, `123`, `null`) → `INVALID_REQUEST`. Mọi khóa ngoài ba trường trên (`roles`, `permissions`, `password`, `passwordHash`, `id`, `createdAt`, `deletedAt`, `deleted_at`, `failedLoginAttempts`, `lockedUntil`, `version`, viết hoa/thường khác...) → `UNSUPPORTED_FIELD`, **không** áp dụng trường hợp lệ đi kèm. Validate toàn bộ trước khi ghi; nhiều trường sai được gộp trong một lỗi `VALIDATION_ERROR`.
  ```json
  {"username": "customer01_updated", "email": "newemail@example.com", "status": "LOCKED"}
  ```
- **Response `200`:** như `GET /users/{id}`, với `Cache-Control: no-store`:
  ```json
  {"success": true, "data": {"id": "550e8400-e29b-41d4-a716-446655440000", "username": "customer01_updated", "email": "newemail@example.com", "status": "LOCKED", "roles": ["CUSTOMER"], "createdAt": "2026-12-20T08:30:00Z", "updatedAt": "2026-12-28T09:30:00.123Z", "lastLoginAt": null, "passwordChangedAt": null}, "timestamp": "2026-12-28T09:30:00.130Z"}
  ```
  `roles` đọc lại từ DB (liên kết chưa thu hồi, vai trò chưa xóa mềm), `[]` nếu không có. Không bao giờ có `passwordHash`, bộ đếm, `lockedUntil`, `deletedAt`, `version`, token, phiên.
- **Lỗi (dạng bao `{success:false, error:{code,message,details}, timestamp}`, `details` là object rỗng hoặc `tên trường → thông điệp`, không echo giá trị):**

| Status | Mã | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai `X-Client-Message-Id` (trước 401, không `no-store`) |
| 401 | `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE` | token thiếu/rác/hết hạn/sai loại |
| 403 | `FORBIDDEN` | thiếu `user:update` (trước mọi kiểm tra còn lại, kể cả `id` và body) |
| 400 | `INVALID_UUID` | `id` sai định dạng |
| 400 | `EMPTY_UPDATE_REQUEST` / `INVALID_REQUEST` / `UNSUPPORTED_FIELD` / `VALIDATION_ERROR` | xem bảng body ở trên |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type` không phải JSON |
| 404 | `USER_NOT_FOUND` | không có hoặc đã xóa mềm (cùng phản hồi) |
| 403 | `SELF_UPDATE_NOT_ALLOWED` | `id` = `sub`, mọi body hợp lệ |
| 409 | `USERNAME_ALREADY_EXISTS` / `EMAIL_ALREADY_EXISTS` | trùng user khác (kể cả đã xóa mềm); username báo trước nếu cả hai trùng |
| 409 | `LAST_ACTIVE_ADMIN_PROTECTED` | thao tác đưa số ADMIN ACTIVE về 0 |
| 503 | `SERVICE_UNAVAILABLE` | DB tạm thời không khả dụng (lỗi khác → `500 INTERNAL_SERVER_ERROR`) |

  `INVALID_STATUS_TRANSITION` (409) khai báo sẵn nhưng **chưa dùng**. Không có `429` (hoãn, ticket 0036).
- **Thứ tự kiểm tra:** `CLIENT_MESSAGE_ID_INVALID` → 401 → 403 `FORBIDDEN` → `INVALID_UUID` → body (`EMPTY_UPDATE_REQUEST`/`INVALID_REQUEST`/`UNSUPPORTED_FIELD`/`VALIDATION_ERROR`) → `404` → `SELF_UPDATE_NOT_ALLOWED` → trùng (409) → `LAST_ACTIVE_ADMIN_PROTECTED` (ADR 0026 điểm 3; design 7.1 xếp khác, ADR thắng).
- **Idempotency / side effects:** idempotent về dữ liệu: gửi lại cùng body là no-op (`200`, không sự kiện, `updatedAt` giữ nguyên). Mỗi thay đổi thật sinh sự kiện bảo mật (xem Data model). Khóa/vô hiệu hóa thu hồi mọi refresh token chưa thu hồi và chưa hết hạn của user. `ACTIVE` đặt `failed_login_attempts = 0`, `locked_until = NULL`; khóa tay có `locked_until = NULL` (không tự mở); `status` giống hiện tại là no-op (kể cả `LOCKED` do đăng nhập sai: giữ `locked_until`). `DISABLED → LOCKED` được phép. **Rate limit / pagination:** không.
- **Hệ quả đã chấp nhận:** access token đã cấp của user bị khóa/vô hiệu hóa vẫn dùng được tới khi hết hạn (≤ 15 phút); đổi username/email không đổi JWT; đổi quyền chỉ có hiệu lực khi token hết hạn.

## Sequence diagram

### Luồng chính: ADMIN khóa một user đang có phiên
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
  F->>F: X-Client-Message-Id, JWT, perms có user:update
  F->>C: authenticated (sub = actor)
  C->>C: StrictUuid.parse, UpdateUserRequest.parse (atomic)
  C->>S: update(actor, target, request, client)
  S->>W: update(...)
  W->>D: SELECT ... FOR UPDATE (user đích)
  W->>D: exists username/email trùng (loại trừ chính user)
  W->>D: vai trò ADMIN của đích?
  W->>G: requireAnotherActiveAdmin(target)
  G->>D: pg_advisory_xact_lock(LOCK_KEY)
  G->>D: count ADMIN ACTIVE khác đích
  D-->>G: >= 1
  W->>D: UPDATE users (status = LOCKED, locked_until = NULL), flush
  W->>D: UPDATE refresh_tokens SET revoked_at ... RETURNING family_id
  W->>D: INSERT user_security_events (ACCOUNT_LOCKED, source ADMIN_MANUAL)
  W->>D: COMMIT (nhả khóa advisory)
  W-->>S: UserDetailResponse
  S-->>C: UserDetailResponse
  C-->>Adm: 200 {success:true,data:{...}} Cache-Control: no-store
  Note over W,D: lỗi ở bất kỳ bước nào => ROLLBACK cả user, token, sự kiện (500/503)
```

### Đua ghi: hai ADMIN (A, B là tất cả) cùng khóa nhau
```mermaid
sequenceDiagram
  participant A as Request A (A khóa B)
  participant B as Request B (B khóa A)
  participant D as Postgres
  A->>D: FOR UPDATE dòng B
  B->>D: FOR UPDATE dòng A
  A->>D: pg_advisory_xact_lock (giành được)
  B->>D: pg_advisory_xact_lock (chờ)
  A->>D: count ADMIN ACTIVE khác B = 1 (A)
  A->>D: UPDATE B = LOCKED, COMMIT
  D-->>B: nhả khóa
  B->>D: count ADMIN ACTIVE khác A = 0 (B đã LOCKED)
  B-->>B: 409 LAST_ACTIVE_ADMIN_PROTECTED, ROLLBACK
```

### Đua ghi: hai request cùng username mới cho hai user khác nhau
```mermaid
sequenceDiagram
  participant A as Request A (user 1)
  participant B as Request B (user 2)
  participant D as Postgres
  A->>D: exists username? (false)
  B->>D: exists username? (false)
  A->>D: UPDATE username, flush (giành index)
  B->>D: UPDATE username, flush (chờ index)
  A->>D: COMMIT
  D-->>B: vi phạm ux_users_username_lower
  B-->>B: dịch theo tên chỉ mục => 409 USERNAME_ALREADY_EXISTS, ROLLBACK
```

## Data model
Không migration; V1–V4 nguyên vẹn. Bảng chạm tới (xem [02-identity-data-model.md](../../../backend/documents/architecture/02-identity-data-model.md)):
- `identity.users`: cập nhật `username`, `email`, `status`, `locked_until`, `failed_login_attempts`, `updated_at` (qua `@PreUpdate`). Chốt cuối cho trùng lặp: `ux_users_username_lower` và `ux_users_email_lower` (V4: `LOWER(...)`, không điều kiện xóa mềm, nên tên/email của user đã xóa mềm không tái dùng được).
- `identity.refresh_tokens`: `revoked_at` đặt cho mọi token chưa thu hồi và chưa hết hạn của user khi `LOCKED`/`DISABLED` (`UPDATE ... RETURNING family_id`, không đếm trước rồi cập nhật). ADR 0026 điểm 1: design nhắc `refresh_sessions`, code dùng bảng này.
- `identity.user_security_events` (chỉ ghi thêm; không CHECK `event_type`): mỗi thay đổi thật một dòng, `user_id` = đích, `actor_user_id` = người gọi, `result = SUCCESS`, `ip_address`, `user_agent` (cắt cho vừa cột), `metadata` JSON:

| `event_type` | Khi | `metadata` |
|---|---|---|
| `USERNAME_CHANGED` | username đổi | `field`, `before`, `after`, `source = ADMIN_MANUAL`, `clientMessageId` |
| `EMAIL_CHANGED` | email đổi | như trên (email là dữ liệu cá nhân: chỉ ở audit, không ở log ứng dụng) |
| `ACCOUNT_LOCKED` | → `LOCKED` | `field = status`, `before`, `after`, `source = ADMIN_MANUAL`, `revokedSessions`, `clientMessageId` |
| `ACCOUNT_DISABLED` | → `DISABLED` | như trên |
| `ACCOUNT_ACTIVATED` | → `ACTIVE` | như trên, không có `revokedSessions` |

  Không bao giờ có mật khẩu, bản băm, token. `SecurityEventType` từ 22 lên 24 giá trị.
- **Khóa:** (1) `users.findByIdForUpdate` (JPQL `PESSIMISTIC_WRITE`, chỉ thấy user chưa xóa mềm → xóa mềm và không tồn tại cùng `404`); (2) chỉ khi một ADMIN ACTIVE rời ACTIVE: `pg_advisory_xact_lock(0x53484F5041444D4E)` (`LastAdminGuard.LOCK_KEY`) rồi `count(*)` ADMIN ACTIVE khác (`status = 'ACTIVE'`, `deleted_at IS NULL`, `user_roles` chưa thu hồi tới `roles.code = 'ADMIN'` chưa xóa mềm). **Thứ tự bắt buộc: dòng đích trước, advisory sau, không khóa thêm dòng user nào sau khi giữ advisory** → không deadlock. Mọi thao tác tương lai có thể làm giảm số ADMIN (gỡ vai trò ADMIN, xóa mềm) phải dùng cùng guard.
- **Không có thay đổi lược đồ**, nên không có `erDiagram` mới.

## Error model
Dùng bao lỗi chung (ADR 0015). Thêm vào `ErrorCode` (chuỗi trùng tên enum, thông điệp tiếng Việt, không chứa giá trị client gửi): `INVALID_REQUEST` (400), `EMPTY_UPDATE_REQUEST` (400), `UNSUPPORTED_FIELD` (400), `SELF_UPDATE_NOT_ALLOWED` (403), `LAST_ACTIVE_ADMIN_PROTECTED` (409), `INVALID_STATUS_TRANSITION` (409, chưa dùng); và hai mã thông điệp theo trường (không bao giờ là `error.code` của response): `UPDATE_USERNAME_INVALID`, `STATUS_INVALID`. Mã mới đứng **sau** `VALIDATION_ERROR`, `FORBIDDEN`, `USERNAME_ALREADY_EXISTS` nên lỗi 400/403/409 của framework vẫn quy về mã cũ (test `UserUpdateErrorCodeTest`). `details`: `VALIDATION_ERROR` → `{ "email": "<thông điệp>", ... }` (tên trường cố định `username|email|status`, không giá trị); `UNSUPPORTED_FIELD` → tên trường lạ **chỉ khi** dạng `[A-Za-z0-9_]{1,50}` (tối đa 10), còn lại bỏ qua. Lệch nhỏ với design 6.1 (mảng `details`): giữ `details` dạng object theo ADR 0015.

## Third-party integrations
N/A.

## Traceability — use case → operation → test
Đường dẫn dưới `backend/src/test/java/com/shopsphere/`; `I` = `identity/UserUpdateApiIntegrationTest.java` (HTTP thật, Postgres 16), `S` = `common/security/UserUpdateSecurityTest.java` (MockMvc, bảo mật thật), `R` = `identity/dto/UpdateUserRequestTest.java`, `W` = `identity/service/UserUpdateWriterTest.java`, `V` = `identity/service/UserUpdateServiceTest.java`, `G` = `identity/service/LastAdminGuardTest.java`, `P` = `identity/repository/UserUpdateRepositoryTest.java`, `M` = `identity/UserUpdateMdcCleanupIntegrationTest.java`.

| TC | Use case | Test (`file:line`) | Kết quả |
|---|---|---|---|
| UU-01 | UC-1 | `I:240` adminChangesEmail · `W:105` · `S:125` | pass |
| UU-02 | UC-1 | `I:276` adminChangesUsername · `W:127` | pass |
| UU-03 | UC-1/2 | `I:289` adminChangesAllThree · `W:137` · `R:44` | pass |
| UU-04 | UC-6 | `I:370` missingTokenIs401 · `S:143` | pass |
| UU-05 | UC-6 | `I:385` invalidExpiredAndWrongTypeTokens · `S:143` | pass |
| UU-06 | UC-6 | `I:398` withoutUserUpdateIs403AndNothingChanges · `S:153` | pass |
| UU-07 | UC-6 | `I:416` forbiddenComesBeforeEveryOtherCheck · `S:169` | pass |
| UU-08 | UC-5 | `I:482` selfUpdateIsForbidden · `W:170` | pass |
| UU-09 | UC-6 | `I:497` malformedIdIs400 · `S:180` | pass |
| UU-10 | UC-6 | `I:506` unknownIdIs404 · `W:159` | pass |
| UU-11 | UC-6 | `I:517` softDeletedUserIs404 | pass |
| UU-12 | UC-1 | `I:306` omittedFieldsStayTheSame · `R:34` | pass |
| UU-13 | UC-6 | `I:552` badBodies (null) · `R:83` · `S:193` | pass |
| UU-14 | UC-6 | `I:552` badBodies (rỗng/khoảng trắng) · `R:94` | pass |
| UU-15 | UC-6 | `I:552`, `I:565` absentBodyIsEmptyUpdate · `R:101`, `R:107` · `S:193` | pass |
| UU-16 | UC-6 | `I:552` ([] / JSON hỏng / `status:1`) · `R:115`, `R:123` | pass |
| UU-17 | UC-6 | `I:552`, `I:598` unsupportedFieldBlocksValidSiblings · `R:135`, `R:141` | pass |
| UU-18 | UC-6 | `I:573` invalidUsernameDetailsNameFieldOnly · `R:152`, `R:162` | pass |
| UU-19 | UC-1 | `I:318` usernameBoundariesAndTrim · `R:54`, `R:75` | pass |
| UU-20 | UC-1/6 | `I:330` emailLengthBoundary · `R:63`, `R:176` | pass |
| UU-21 | UC-6 | `I:552` (status) · `R:186` | pass |
| UU-22 | UC-6 | `I:585` oneBadFieldRejectsTheWholeRequest · `R:195` | pass |
| UU-23 | UC-1 | `I:615` duplicateUsernameIs409 · `W:180` | pass |
| UU-24 | UC-1 | `I:628` duplicateEmailIs409 · `W:191` | pass |
| UU-25 | UC-1 | `I:640` softDeletedUserKeepsItsNameAndEmail · `P:75` | pass |
| UU-26 | UC-1 | `I:341` caseOnlyChangeOfOwnUsernameIsAllowed · `W:127` · `P:52` | pass |
| UU-27 | UC-1 | `I:664` noOpKeepsUpdatedAtAndWritesNothing · `W:146` | pass |
| UU-28 | UC-1 | `I:680` onlyTheChangedFieldProducesAnEvent · `W:137` | pass |
| UU-29 | UC-2 | `I:694` lockRevokesAllRefreshTokens · `W:218` | pass |
| UU-30 | UC-2 | `I:715` disableRevokesTokens · `W:239` | pass |
| UU-31 | UC-3 | `I:727` activateAfterAutoLockResetsLockoutAndAllowsLogin · `W:251` | pass |
| UU-32 | UC-3 | `I:745` activateFromDisabled | pass |
| UU-33 | UC-2 | `I:757` manualLockNeverAutoUnlocks · `domain/UserBehaviorTest` manualLockClearsLockedUntil... | pass |
| UU-34 | UC-2 | `I:775` lockedToDisabled · `W:239` | pass |
| UU-35 | UC-2 | `I:787` disabledToLocked · `W:266` | pass |
| UU-36 | UC-4 | `I:830` lastActiveAdminCannotBeLockedOrDisabled, `I:849` · `W:290` · `G:26` · `P:87`, `P:100` | pass |
| UU-37 | UC-4 | `I:860` oneOfTwoAdminsCanBeLocked · `G:35` | pass |
| UU-38 | UC-4 | `I:1005` twoAdminsLockingEachOtherNeverLeavesZeroAdmins (có rào), `I:1030` ...Repeatedly, `I:1050` · `G:43` | pass |
| UU-39 | UC-4 | `I:353` adminTargetCanChangeEmailAndUsernameEvenWhenLast · `W:306` | pass |
| UU-40 | UC-1 | `I:936` twoRequestsSameUsernameBothPassPrecheckThenIndexDecides (có rào), `I:963`, `I:980` (email) · `W:203` | pass |
| UU-41 | UC-2 | `I:1071` eventWriteFailureRollsEverythingBack | pass |
| UU-42 | UC-2 | `I:1090` tokenRevocationFailureRollsEverythingBack | pass |
| UU-43 | UC-1 | `I:240`, `I:1154` noSensitiveDataInAnyResponse | pass |
| UU-44 | UC-1/2 | `I:1128` logsAndAuditAreClean · `V:62` · `R:204` | pass |
| UU-45 | UC-6 | `I:429` missingClientMessageIdIs400BeforeAuth | pass |
| UU-46 | UC-6 | `I:444` nonJsonContentTypeIs415 · `S:212` | pass |
| UU-47 | UC-6 | `I:461` methodsAndPermissionsAreIndependent · `S:240`, `S:259` · hồi quy 0038/0039 (`UserDetailSecurityTest`, `UserListSecurityTest`) | pass |
| UU-48 | UC-6 | `I:461` · `S:162` userUpdateAloneIsEnough | pass |
| UU-49 | UC-7 | `I:1107` databaseFailuresAre503Or500 · `V:62` | pass |
| UU-50 | — | `architecture/*`, `ModuleBoundaryTest` (chạy trong `clean verify`) | pass |
| UU-51 | UC-1 | `I:353` · `W:306` | pass |
| UU-52 | UC-6 | `R:168` lookAlikeUnicodeIsRejected | pass |
| UU-53 | UC-2 | `I:812` lockedUsersAccessTokenWorksUntilExpiryButRefreshTokensAreRevoked | pass |
| UU-54 | UC-2 | `I:694`, `I:812` (refresh token `revoked_at` đã đặt; chưa có API refresh nên kiểm bằng DB) | pass |
| — | MDC | `M:52` userIdIsClearedAfterEveryUpdateRequest | pass |

Test tự kiểm test đua (mutation thủ công trên bản sao): bỏ `pg_advisory_xact_lock` → `I:1005` ra `[200, 200]` (số ADMIN về 0) nên đỏ; bỏ dịch lỗi unique theo tên chỉ mục → `I:936`/`I:980` ra `[200, 500]` nên đỏ.

## Compatibility & migration
Không migration, không đổi endpoint đang có ngoài mục "Thay đổi hành vi" ở đầu doc. Frontend/`qa`: `Allow` của `405` trên `/users/{id}` nay là `GET, PATCH`; `PATCH` cần token có `user:update` (ADMIN baseline có). Rollback: bỏ dòng `PATCH` trong `SecurityConfig` (route trở về `405`); dữ liệu và schema không đổi nên không cần hoàn tác.

## Assumptions & open questions
1. **Username theo đúng regex của design**, không áp thêm quy tắc đăng ký (bắt đầu/kết thúc bằng chữ-số, tên dành riêng `admin`, `root`...). ADMIN có thể đặt `_abc` hoặc `admin`. Đề xuất giữ nguyên; **Owner quyết** nếu muốn đồng nhất với đăng ký.
2. **Mã `INVALID_REQUEST` (400)** có trong design 6.2 nhưng không có trong `ErrorCode` hiện tại (lỗi JSON hỏng ở endpoint khác là `VALIDATION_ERROR`, conventions mục 6). Đã thêm và chỉ dùng cho `PATCH /users/{id}`; endpoint khác giữ `VALIDATION_ERROR`. Hai mã thông điệp theo trường `UPDATE_USERNAME_INVALID`, `STATUS_INVALID` được thêm để thông điệp đúng hợp đồng (không dùng lại `USERNAME_INVALID` vì thông điệp của nó nêu quy tắc đăng ký).
3. **`User.lock()` nay xóa `locked_until`** (Javadoc cũ đã hứa "không có `lockedUntil`"): cần để khóa tay không tự mở khi mốc cũ còn sót lại (ADR 0026 điểm 5, 6). các test cũ dùng `lock()` vẫn xanh.
4. **Audit lưu email** (ADR 0026 điểm 10) trái câu cũ trong `02-identity-data-model.md` mục 5 ("không ghi email vào metadata"); đã sửa tài liệu đó thành ngoại lệ có chủ đích cho `EMAIL_CHANGED`/`USERNAME_CHANGED`. Log ứng dụng vẫn không có email.
5. **Không có `If-Match`/version**: hai ADMIN sửa cùng user cùng lúc thì ghi cuối thắng ở mức từng trường (khóa dòng tuần tự hóa chúng; trường nào bằng giá trị hiện tại tại thời điểm đó là no-op). Chấp nhận ở MVP.
6. **Khóa hàng loạt** cho tới khi có `429` (ticket 0036): ADMIN hoặc token bị đánh cắp có thể khóa nhiều user (ADR 0026 hệ quả).
7. `500` (không phải `503`) khi DB dừng giữa chừng được chấp nhận như 0033–0039 (ADR 0026 điểm 12).

## Verification
Xem mục Outcome của ticket: số test `clean verify`, và các lần `curl` thật trên Postgres 16 (token ADMIN và token không quyền).
