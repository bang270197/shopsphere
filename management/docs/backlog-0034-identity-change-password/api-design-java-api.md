# API design — Identity: đổi mật khẩu `POST /api/v1/auth/change-password` (java-api)

**Ticket:** [backlog/0034-identity-change-password-api.md](../../backlog/0034-identity-change-password-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-25
**Compatibility:** new (endpoint mới). Trước đây đường dẫn này `401 UNAUTHORIZED` (denyAll). Mã lỗi mới `INVALID_CURRENT_PASSWORD` (401), `NEW_PASSWORD_SAME_AS_CURRENT` (400). Thay đổi hành vi nhỏ của domain: `User.changePassword` nay cũng đặt `failedLoginAttempts = 0` (chỉ endpoint này gọi). Không migration, không biến môi trường mới.

## Overview
Cho người dùng đang đăng nhập đổi mật khẩu của chính mình, thu hồi mọi phiên. Hợp đồng chốt ở [ADR 0022](../../decisions/0022-change-password-api-contract.md); dùng lại bộ xác thực Bearer (ADR 0020, matcher mở rộng).

## Endpoints

### `POST /api/v1/auth/change-password`
- **Auth:** `Authorization: Bearer <access token>`; `userId` lấy từ `sub`, không bao giờ từ body.
- **Header bắt buộc:** `X-Client-Message-Id` (thiếu/sai → `400 CLIENT_MESSAGE_ID_INVALID`, trước 401); `Content-Type: application/json`.
- **Request body** (JSON chặt: trường lạ như `userId`, `passwordHash`, `status`, `roles`, `lockedUntil` bị `400`):
```json
{ "currentPassword": "OldPassword123", "newPassword": "NewPassword456", "confirmNewPassword": "NewPassword456" }
```
| Trường | Quy tắc |
|---|---|
| `currentPassword` | bắt buộc, không rỗng (`FIELD_REQUIRED`); không áp chính sách độ dài; không trim |
| `newPassword` | bắt buộc; `@ValidPassword`: >= 8 ký tự (code point), <= 72 byte UTF-8, không NUL/surrogate lẻ (`PASSWORD_TOO_SHORT` / `PASSWORD_TOO_LONG` / `PASSWORD_INVALID`); không trim, không normalize |
| `confirmNewPassword` | bắt buộc; phải bằng chính xác `newPassword` (`PASSWORD_MISMATCH`) |
- **Response `200`:**
```json
{ "success": true,
  "data": { "message": "Đổi mật khẩu thành công", "passwordChangedAt": "2026-12-25T09:15:03.571Z", "revokedSessions": 3 },
  "timestamp": "2026-12-25T09:15:03.635Z" }
```
  Header: `Cache-Control: no-store`, `Set-Cookie: refresh_token=; Path=/api/v1/auth; Max-Age=0; HttpOnly; SameSite=Lax` (thêm `Secure` khi `REFRESH_COOKIE_SECURE=true`; cùng thuộc tính với login/logout), `X-Request-Id`, `X-Client-Message-Id`. `revokedSessions` = số `family_id` bị thu hồi lần này (0 nếu không có phiên ACTIVE). Không có token, mật khẩu, hash trong body; không cấp token mới. Thời gian UTC ISO-8601 cắt mili giây.
- **Lỗi** (bao ADR 0015, thông điệp tiếng Việt, không `Set-Cookie`):

| HTTP | `error.code` | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai mã tương quan (trước 401) |
| 400 | `VALIDATION_ERROR` | thiếu/null/rỗng, JSON hỏng, trường lạ, mật khẩu mới ngắn/dài/không hợp lệ; `error.details` có thông điệp theo trường |
| 400 | `PASSWORD_MISMATCH` | `newPassword` != `confirmNewPassword` |
| 400 | `NEW_PASSWORD_SAME_AS_CURRENT` (mới) | mật khẩu mới trùng mật khẩu hiện tại (kiểm sau khi mật khẩu hiện tại đúng) |
| 401 | `MISSING_ACCESS_TOKEN` / `INVALID_ACCESS_TOKEN` / `ACCESS_TOKEN_EXPIRED` / `UNSUPPORTED_TOKEN_TYPE` | như ADR 0020; `INVALID_ACCESS_TOKEN` cũng khi không có bản ghi user |
| 401 | `INVALID_CURRENT_PASSWORD` (mới) | sai mật khẩu hiện tại (không đổi gì, không sự kiện, không tăng bộ đếm, không khóa) |
| 403 | `ACCOUNT_NOT_ACTIVE` | `status` LOCKED/DISABLED hoặc `deleted_at` khác null (gồm user bị khóa do đăng nhập sai: status LOCKED + `locked_until`, cũng 403; Owner chốt 2026-12-25) |
| 500 | `INTERNAL_SERVER_ERROR` | lỗi bất ngờ (rollback); không lộ chi tiết |
| 503 | `SERVICE_UNAVAILABLE` | DB tạm thời không dùng được (mở/commit transaction, mất kết nối, timeout) |

  Phương thức khác (GET/PUT/PATCH/DELETE) không phải 200 (`denyAll`). `429` hoãn (ngoài phạm vi, ADR 0022 điểm 8). **Frontend phải phân biệt `401 INVALID_CURRENT_PASSWORD` với 401 của token** (không làm mới token, không đăng xuất).
- **Side effects:** một transaction: `users` (`password_hash`, `password_changed_at`, `failed_login_attempts = 0`, `updated_at`), `refresh_tokens.revoked_at` cho mọi token chưa thu hồi và chưa hết hạn, một dòng `user_security_events` `PASSWORD_CHANGED`. `userId` vào MDC cho log của lượt này, dọn trong `finally`; log thành công chỉ có `revokedSessions` và `userId`.

## Flowchart (quyết định)
```mermaid
flowchart TD
  A[POST /auth/change-password] --> B{Mã tương quan hợp lệ?}
  B -- không --> B1[400]
  B -- có --> C{Bearer hợp lệ?}
  C -- không --> C1[401 theo mã token]
  C -- có --> D{Validate body}
  D -- không --> D1[400 VALIDATION_ERROR]
  D -- có --> E{new = confirm?}
  E -- không --> E1[400 PASSWORD_MISMATCH]
  E -- có --> F[ChangePasswordWriter: findByIdIncludingDeletedForUpdate]
  F -- không có --> F1[401 INVALID_ACCESS_TOKEN]
  F -- có --> G{deletedAt null và ACTIVE?}
  G -- không --> G1[403 ACCOUNT_NOT_ACTIVE]
  G -- có --> H{matches current?}
  H -- không --> H1[401 INVALID_CURRENT_PASSWORD]
  H -- có --> I{new != current?}
  I -- không --> I1[400 NEW_PASSWORD_SAME_AS_CURRENT]
  I -- có --> J[encode, update user, revoke, ghi sự kiện]
  J --> K[200 + clear cookie + no-store]
```

## Sequence diagram
```mermaid
sequenceDiagram
  actor U as Client
  participant CF as CorrelationFilter
  participant BF as BearerAuthenticationFilter
  participant C as AuthController
  participant S as AuthChangePasswordService
  participant W as ChangePasswordWriter (tx)
  participant D as Postgres
  U->>CF: POST /api/v1/auth/change-password (Bearer, X-Client-Message-Id, body)
  CF->>BF: hợp lệ (sai: 400)
  BF-->>U: 401 nếu token lỗi
  BF->>C: SecurityContext(userId = sub)
  C->>C: @Valid body (sai: 400 VALIDATION_ERROR), MDC userId
  C->>S: changePassword(userId, request, client)
  S->>S: new == confirm? (sai: 400 PASSWORD_MISMATCH)
  S->>W: change(userId, request, client)
  W->>D: BEGIN; SELECT * FROM identity.users WHERE id = :id FOR UPDATE
  alt không có bản ghi
    W-->>U: 401 INVALID_ACCESS_TOKEN (rollback)
  else xóa mềm hoặc không ACTIVE
    W-->>U: 403 ACCOUNT_NOT_ACTIVE
  else sai mật khẩu hiện tại
    W-->>U: 401 INVALID_CURRENT_PASSWORD (không ghi gì)
  else mật khẩu mới trùng cũ
    W-->>U: 400 NEW_PASSWORD_SAME_AS_CURRENT
  else hợp lệ
    W->>D: UPDATE users SET password_hash, password_changed_at, failed_login_attempts = 0, updated_at
    W->>D: UPDATE refresh_tokens SET revoked_at = :now WHERE user_id AND revoked_at IS NULL AND expires_at > :now RETURNING family_id
    W->>D: INSERT user_security_events (PASSWORD_CHANGED, SUCCESS, metadata)
    W->>D: COMMIT
    W-->>S: ChangePasswordResponse
    S-->>C: data
    C-->>U: 200 + Set-Cookie xóa refresh_token + Cache-Control no-store
  end
  Note over S,D: lỗi hạ tầng tạm thời (mở/commit transaction, mất kết nối): 503; lỗi khác: rollback, 500
```

## Data model
Không migration (V1–V4 nguyên vẹn, `git diff` rỗng); chi tiết ở [02-identity-data-model.md](../../../backend/documents/architecture/02-identity-data-model.md). Bảng dùng: `identity.users`, `identity.refresh_tokens`, `identity.user_security_events`. Thêm `UserRepository.findByIdIncludingDeletedForUpdate(id)` (native `select * from identity.users where id = :id for update`: phân biệt "không có bản ghi" với "đã xóa mềm" mà `@SQLRestriction` làm JPQL không thấy, và khóa dòng). Thu hồi dùng lại `RefreshTokenRepository.revokeActiveReturningFamilies`. Sự kiện `PASSWORD_CHANGED` (đã có trong `SecurityEventType`): `result = SUCCESS`, `user_id = actor_user_id = sub`, `ip_address`, `user_agent`, `metadata = {revokedSessions, reason: "PASSWORD_CHANGED", clientMessageId}`; không có mật khẩu, hash, token, cookie. Điểm lệch design so với schema thật (không có bảng `refresh_sessions`): xem ADR 0022 điểm 1.

## Error model
`ErrorCode.NEW_PASSWORD_SAME_AS_CURRENT` (400) đặt sau `PASSWORD_MISMATCH`; `ErrorCode.INVALID_CURRENT_PASSWORD` (401) đặt sau `UNSUPPORTED_TOKEN_TYPE` để lỗi 401/400 của framework vẫn ra `UNAUTHORIZED`/`VALIDATION_ERROR`. Lỗi validate mật khẩu mới dùng các mã hiện có của đăng ký, hiện trong `error.details` theo trường.

## Cấu trúc code
- `common/security`: `SecurityConfig` thêm `.requestMatchers(POST, "/api/v1/auth/change-password").authenticated()`; matcher của `BearerAuthenticationFilter` thêm đường dẫn này. Phần còn lại `denyAll`.
- `identity`: `AuthController.changePassword`, `AuthChangePasswordService` (không transactional: kiểm khớp xác nhận, đổi lỗi hạ tầng tạm thời → 503), `ChangePasswordWriter` (`@Transactional`), `ChangePasswordRequest`/`ChangePasswordResponse` (record), `User.changePassword` (+ reset bộ đếm).
- **Quyết định thực thi:** so BCrypt (hiện tại và mã hóa mật khẩu mới) nằm **trong** khóa dòng (ADR 0022 điểm 6 cho phép `matches` ngoài khóa "nếu có thể"; chọn trong khóa để đơn giản và luôn kiểm trên dữ liệu mới nhất; chỉ khóa dòng của chính user). Mật khẩu mới được so bằng `equals` với mật khẩu hiện tại sau khi mật khẩu hiện tại đã khớp hash.
- `passwordChangedAt` cắt về micro giây (độ chính xác cột `timestamptz`), JSON hiển thị mili giây.

## Third-party integrations
N/A.

## Traceability — use case → test case → test
| Use case | Test case | Test |
|---|---|---|
| UC-1 | CP-01, 02, 03, 26, 32 | `ChangePasswordApiIntegrationTest.changeSucceedsRevokesAllAndRecordsEvent`; `ChangePasswordWriterTest.successUpdatesRevokesAndRecordsEvent` |
| UC-1 | CP-01 (Secure) | `ChangePasswordCookieSecureIntegrationTest.clearingCookieIsSecureWhenConfigured` |
| UC-1 | CP-04 | `noActiveSessionsStillChanges`; `ChangePasswordWriterTest.zeroSessionsStillChangesAndRecords` |
| UC-1 | CP-09, 10 | `newPasswordMinimumLength`, `newPasswordMaximumBytes`; `ChangePasswordRequestTest.newPasswordLengthRules` |
| UC-1 | CP-11 | `passwordsAreNeverTrimmedOrNormalized`; `ChangePasswordRequestTest.validRequestKeepsEverySpace` |
| UC-1 | CP-18 | `userLockedByRealLoginFailuresGets403` (khóa qua API login thật → 403, không đổi gì) |
| UC-1 | (domain) | `UserBehaviorTest.changePasswordResetsFailedAttemptsButKeepsLockAndStatus` |
| UC-2 | CP-05 | `wrongCurrentPasswordNeverLocksOrChangesAnything`; `ChangePasswordWriterTest.wrongCurrentPasswordChangesNothing`; `ChangePasswordErrorCodeTest` |
| UC-2 | CP-06 | `mismatchedConfirmationIs400`; `AuthChangePasswordServiceTest.mismatchIsRejectedBeforeAnyWrite` |
| UC-2 | CP-07 | `sameAsCurrentIs400AfterCurrentPasswordCheck`; `ChangePasswordWriterTest.sameAsCurrentIsRejected` |
| UC-2 | CP-08 | `invalidBodiesAre400AndChangeNothing`; `ChangePasswordRequestTest.missingFieldsAreReported` |
| UC-2 | CP-19 | `forbiddenFieldsInBodyAreRejected`; `ChangePasswordRequestTest.unknownFieldsAreRejectedByStrictJson` |
| UC-3 | CP-12 | `missingOrNonBearerIs401` |
| UC-3 | CP-13 | `invalidJwtsAre401` |
| UC-3 | CP-14 | `expiredTokenIs401` |
| UC-3 | CP-15 | `wrongTokenTypeIs401` |
| UC-3 | CP-16 | `unknownUserIs401`; `ChangePasswordWriterTest.unknownUserIsInvalidAccessToken`; `ChangePasswordRepositoryTest.unknownIdIsEmpty` |
| UC-3 | CP-17 | `inactiveUsersGet403`; `ChangePasswordWriterTest.inactiveOrDeletedIsForbidden`; `ChangePasswordRepositoryTest.findsLiveAndSoftDeletedUsers` |
| UC-3 | CP-20 | `passwordUpdateFailureRollsBack` |
| UC-3 | CP-21 | `revokeFailureRollsBackPasswordUpdate` |
| UC-3 | CP-22 | `eventFailureRollsBackEverything` |
| UC-3 | CP-23 | `infrastructureFailureIs503`; `AuthChangePasswordServiceTest.transientInfrastructureFailureBecomes503` |
| UC-3 | CP-28 | `missingOrBadClientMessageIdIs400First` |
| UC-4 | CP-24 | `concurrentChangesAreSerialized` (6 vòng); `ChangePasswordRepositoryTest` (khóa dòng) |
| UC-1 | CP-25 | `oldRefreshTokensAreRevokedInDatabase` |
| Chung | CP-27 | `logsNeverContainSecrets`; `ChangePasswordMdcCleanupIntegrationTest.userIdIsClearedAfterEveryChangePasswordRequest`; `ChangePasswordRequestTest.toStringHidesPasswords`; `AuthChangePasswordServiceTest.transientInfrastructureFailureBecomes503` |
| Chung | CP-29 | `errorEnvelopeIsUniform`; `assertError` trong mọi test lỗi |
| Chung | CP-30, 31 | `otherMethodsNeverSucceed`, `otherEndpointsStayAsBefore`; `SecurityEnvelopeTest`; `ControllerRulesTest`, `ModuleBoundaryTest` |
