# API design — Identity: xóa mềm user `DELETE /api/v1/users/{id}` (java-api)

**Ticket:** [backlog/0042-identity-delete-user-api.md](../../backlog/0042-identity-delete-user-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-29 · **Version:** 1.0
Hợp đồng: [design](../../decisions/design-delete-user.md) + [ADR 0028](../../decisions/0028-delete-user-api-contract.md) (thắng khi mâu thuẫn). Test cases: [test-cases.md](test-cases.md).

## Compatibility
- **Thêm** endpoint `DELETE /users/{id}` và quyền `user:delete`: **migration V5** (chỉ thêm file; V1–V4 nguyên vẹn, checksum không đổi). `ErrorCode` thêm `SELF_DELETE_NOT_ALLOWED` (403).
- **Thay đổi quan sát được (không phá client hiện có):** `Allow` của `405` trên `/users/{id}` nay là tập `GET, PATCH, DELETE` (so theo tập; `/users` vẫn `GET`); `DELETE /users/{id}` từng là `405`, nay là handler cần `user:delete` (token chỉ có `user:read` ra `403` thay vì `405`). **Không `BREAKING`** cho consumer hiện có (chưa có frontend dùng).
- Token ADMIN cấp **trước** V5 chưa có `user:delete` trong `perms` tới khi đăng nhập lại (≤ 15 phút, ADR 0028 điểm 3).

## Overview
`DELETE /api/v1/users/{id}` xóa mềm một tài khoản trong **một transaction** ([`UserDeleteWriter`](../../../backend/src/main/java/com/shopsphere/identity/service/UserDeleteWriter.java)): khóa dòng đích, kiểm tự xóa, bảo vệ ADMIN cuối, `UPDATE deleted_at/updated_at`, thu hồi refresh token, ghi `ACCOUNT_DELETED`. `UserDeleteService` điều phối (`@PreAuthorize("hasAuthority('user:delete')")`, đổi lỗi hạ tầng sang 503, không `@Transactional`). `UserController.delete` (`extends BaseController`, `no-store`, MDC `userId` dọn trong `finally`).

## Endpoint

### `DELETE /api/v1/users/{id}`
- **Auth / permissions:** `Authorization: Bearer <access token>` có `perms` ∋ `user:delete` (kiểm ở `SecurityConfig` bằng claim, không tra DB; độc lập với `user:read`/`user:update`); `X-Client-Message-Id` bắt buộc. Người gọi lấy từ `sub`.
- **Request:** không body (nếu client gửi kèm thì bị bỏ qua: không đọc, không echo, không dùng `reason`/`userId`). `{id}` UUID 8-4-4-4-12 (`StrictUuid`).
- **Response `200`** (`Cache-Control: no-store`):
  ```json
  {"success": true, "data": {"id": "550e8400-e29b-41d4-a716-446655440000", "deleted": true, "deletedAt": "2026-12-29T02:30:00.123Z", "revokedSessions": 2}, "timestamp": "2026-12-29T02:30:00.456Z"}
  ```

| Trường | Kiểu | Ghi chú |
|---|---|---|
| `id` | UUID | user vừa xóa |
| `deleted` | boolean | luôn `true` |
| `deletedAt` | ISO-8601 UTC (mili giây) | đúng bằng `deleted_at` **và** `updated_at` trong DB và `metadata.deletedAt` của sự kiện |
| `revokedSessions` | số nguyên ≥ 0 | số refresh token chuyển sang thu hồi **trong chính request này** (đếm token như ADR 0027, không đếm family); `0` khi không còn token |

  Không có username, email, vai trò, mật khẩu, token. DTO: [`UserDeleteResponse`](../../../backend/src/main/java/com/shopsphere/identity/dto/UserDeleteResponse.java).
- **Thứ tự kiểm tra:** `400 CLIENT_MESSAGE_ID_INVALID` → `401` → `403 FORBIDDEN` → `400 INVALID_UUID` → `404 USER_NOT_FOUND` → `403 SELF_DELETE_NOT_ALLOWED` → (transaction) khóa dòng đích (đã xóa → `404`) → `409 LAST_ACTIVE_ADMIN_PROTECTED` → ghi.
- **Lỗi** (bao `{success:false, error:{code,message,details}, timestamp}`):

| Status | Mã | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai `X-Client-Message-Id` (trước 401) |
| 401 | `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE` | token thiếu/rác/hết hạn/sai loại |
| 403 | `FORBIDDEN` | thiếu `user:delete` (trước kiểm `id`) |
| 400 | `INVALID_UUID` | `id` sai định dạng (không echo) |
| 404 | `USER_NOT_FOUND` | không có, đã xóa mềm, hoặc thua cuộc đua xóa đồng thời |
| 403 | `SELF_DELETE_NOT_ALLOWED` | `id` = `sub` (sau 404) |
| 409 | `LAST_ACTIVE_ADMIN_PROTECTED` | đích là ADMIN ACTIVE cuối cùng |
| 503 / 500 | `SERVICE_UNAVAILABLE` / `INTERNAL_SERVER_ERROR` | DB tạm thời không khả dụng (cả bước tra đích) / lỗi khác (rollback toàn bộ) |
| 405 | `METHOD_NOT_ALLOWED` | `POST`/`PUT` trên `/users/{id}` (`Allow: GET, PATCH, DELETE`); `DELETE /users` (`Allow: GET`); sau 401 → 403 |

  Không có `429` (hoãn, ticket 0036).

## Sequence diagram
```mermaid
sequenceDiagram
    autonumber
    participant C as Client (ADMIN)
    participant S as SecurityConfig + BearerFilter
    participant K as UserController
    participant V as UserDeleteService
    participant W as UserDeleteWriter (@Transactional)
    participant DB as Postgres
    C->>S: DELETE /api/v1/users/{id} (Bearer, X-Client-Message-Id)
    S-->>C: 400/401/403 nếu header, token hoặc user:delete sai
    S->>K: chuyển tiếp (sub = actor)
    K->>K: StrictUuid.parse(id) (400 INVALID_UUID)
    K->>V: requireDeletable(actor, id)
    V->>DB: SELECT user chưa xóa (không khóa)
    V-->>K: 404 nếu không có, 403 SELF_DELETE_NOT_ALLOWED nếu actor = id
    K->>V: delete(actor, id, client)
    V->>W: delete(...)
    W->>DB: BEGIN, SELECT ... FOR UPDATE (user)
    DB-->>W: dòng (đã xóa/không có: 404)
    opt đích là ADMIN ACTIVE
        W->>DB: pg_advisory_xact_lock, đếm ADMIN ACTIVE khác
        DB-->>W: 0 thì 409 và ROLLBACK
    end
    W->>DB: UPDATE users SET deleted_at, updated_at WHERE deleted_at IS NULL
    W->>DB: UPDATE refresh_tokens SET revoked_at ... RETURNING family_id
    W->>DB: INSERT user_security_events ACCOUNT_DELETED
    W->>DB: COMMIT
    W-->>V: UserDeleteResponse
    V-->>K: kết quả (lỗi hạ tầng tạm thời đổi sang 503)
    K-->>C: 200 {id, deleted, deletedAt, revokedSessions}, no-store
```

## Data model
- **Migration `V5__identity_user_delete_permission.sql`:** `INSERT permissions (user:delete, "Xóa người dùng", user, delete)` và `INSERT role_permissions` cho `ADMIN`, cả hai có `NOT EXISTS` (idempotent với dữ liệu đã có; bản xóa mềm cũ không chặn). 12 → **13 quyền**; ADMIN 13, STAFF 3, CUSTOMER 3. Không đụng bảng khác, không sửa V1–V4.
- **`users`:** `deleted_at` và `updated_at` đặt bằng một mốc cắt mili giây (câu `UPDATE` native `UserRepository.softDelete`, điều kiện `deleted_at IS NULL`, không qua `@PreUpdate`). Không xóa vật lý (`UserHardDeleteRuleTest` xanh). `user_roles`, `roles` giữ nguyên.
- **`refresh_tokens`:** `revokeActiveReturningFamilies(userId, now)` (token chưa thu hồi và chưa hết hạn). Không có cột lý do thu hồi: lý do ở metadata sự kiện (ADR 0028 điểm 7).
- **`user_security_events`:** một dòng `ACCOUNT_DELETED` (`user_id` = đích, `actor_user_id` = người gọi, `result = SUCCESS`, IP, user agent) với `metadata {source: ADMIN_MANUAL, oldStatus, deletedAt, revokedSessions, clientMessageId}`; không username/email/mật khẩu/token. Ghi **một** lần nhờ khóa dòng.
- **Khóa:** dòng user đích (`FOR UPDATE`) trước, khóa advisory `LastAdminGuard.LOCK_KEY` sau (chỉ khi đích là ADMIN ACTIVE), không khóa thêm dòng user nào sau đó (coding-conventions mục 10F).

## Third-party integration
Không có.

## Truy vết use case → thao tác → test
| Test case | Use case | Thao tác | Test tự động (backend) |
|---|---|---|---|
| XD-01, 07, 12 | UC-1 | xóa ACTIVE, mốc khớp, không xóa vật lý | `UserDeleteApiIntegrationTest.adminDeletesActiveUser`; `UserDeleteWriterTest.deletesAndReturnsCompactResult`; `UserDeleteResponseTest` |
| XD-02, 03, 26 | UC-1, UC-2 | LOCKED/DISABLED, ADMIN không ACTIVE | `deletesLockedAndDisabledUsers`; `UserDeleteWriterTest.inactiveAdminSkipsGuard` |
| XD-04, 20 | UC-1 | đã xóa / không tồn tại → 404 | `deletingTwiceIs404`, `unknownAndMalformedIds`; `UserDeleteWriterTest.missingTargetIs404AndWritesNothing` |
| XD-05, 21 | UC-1 | tự xóa 403, 404 trước self | `selfDeleteIsForbidden`, `notFoundComesBeforeSelfDelete`; `UserDeleteServiceTest.requireDeletableChecksExistenceThenSelf` |
| XD-06, 24 | UC-2 | ADMIN cuối 409, còn người khác thì 200 | `lastActiveAdminIsProtected`, `adminCanDeleteAnotherAdminWhenOneRemains`; `UserDeleteWriterTest.lastActiveAdminIs409AndWritesNothing` |
| XD-08, 09 | UC-1 | `revokedSessions` đúng / 0 | `revokesOnlyActiveRefreshTokens`; `UserDeleteWriterTest.countsRevokedTokens` |
| XD-10 | UC-1 | `user_roles` giữ nguyên | `keepsRoleAssociations` |
| XD-11, 35 | UC-1 | đúng 1 sự kiện, không dữ liệu nhạy cảm | `writesExactlyOneAccountDeletedEvent`, `logsAreClean`; `UserDeleteWriterTest.writesExactlyOneAccountDeletedEvent` |
| XD-13 | UC-1 | rollback khi ghi sự kiện/thu hồi token/UPDATE lỗi | `eventWriteFailureRollsEverythingBack`, `tokenRevocationFailureRollsEverythingBack`, `softDeleteStatementFailureRollsEverythingBack` |
| XD-14 | UC-3 | hai request xóa cùng user | `twoDeletesOfSameUserBothPassPrecheck` (rào ép), `concurrentDeletesRepeatedly` (12 vòng 2 và 4 request) |
| XD-15 | UC-4 | list/GET/PATCH user đã xóa | `deletedUserIsInvisibleEverywhere` |
| XD-16 | UC-4 | đăng nhập bị từ chối, token thu hồi | `deletedUserCannotLogIn` |
| XD-17, 32 | UC-1 | 401 bốn mã; thiếu header 400 | `tokenProblemsAre401`, `missingClientMessageIdIs400BeforeAuth`; `UserDeleteSecurityTest` |
| XD-18, 19 | UC-1 | 403 trước 400/404; `INVALID_UUID` | `withoutUserDeleteIs403BeforeAnyIdCheck`; `UserDeleteSecurityTest.malformedIdIs400` |
| XD-22 | UC-4 | username/email không tái dùng | `deletedUsernameAndEmailAreNeverReused` |
| XD-23, 25 | UC-2 | hai ADMIN xóa nhau; xóa + khóa đồng thời | `twoAdminsDeletingEachOtherNeverLeavesZeroAdmins` (rào ép), `...Repeatedly`, `twoConcurrentDeletesAmongThreeAdminsKeepOne`, `deleteAndLockByDifferentCallersKeepInvariant` |
| XD-27, 28 | UC-5 | Flyway V4 có dữ liệu → V5; DB mới | `UserDeleteMigrationTest` (4 ca), `IdentitySchemaTest` |
| XD-29 | UC-5 | ADMIN có `user:delete` trong `perms` | `IdentityRepositoryTest.adminHasAllThirteenPermissions` (quyền hiệu lực nạp vào JWT khi đăng nhập); chạy thật bằng curl |
| XD-30 | UC-1 | body bị bỏ qua | `bodyIsIgnored`; `UserDeleteSecurityTest.bodyIsIgnored` |
| XD-31 | UC-1 | không dữ liệu cá nhân, `no-store` | `adminDeletesActiveUser`, `UserDeleteResponseTest` |
| XD-33 | UC-1 | 405 `Allow` theo tập | `methodsAndPermissionsAreIndependent`; `UserDeleteSecurityTest.otherMethodsAre405WithAllowSet`; `UserDetailSecurityTest`, `UserUpdateSecurityTest`, `UserDetailApiIntegrationTest`, `UserUpdateApiIntegrationTest` |
| XD-34 | UC-1 | 503/500 | `databaseFailuresAre503Or500`; `UserDeleteServiceTest.infrastructureFailuresBecome503` |
| XD-36 | — | ArchUnit, `ModuleBoundaryTest`, `UserHardDeleteRuleTest`, hồi quy 0038–0041 | toàn bộ `clean verify` |
| XD-37 | UC-4 | access token cũ sống tới `exp` | `deletedUsersAccessTokenWorksUntilExpiry` |
| XD-38 | UC-3 | lost update PATCH vs DELETE | `deleteAndPatchEmailConcurrentlyIsConsistent`, `deleteAndPatchStatusConcurrentlyDoesNotDoubleCountTokens` |
| MDC | — | `userId` dọn trong `finally` | `UserDeleteMdcCleanupIntegrationTest` |

## Assumptions & open questions
- **Mốc thời gian mili giây (chọn mặc định an toàn):** design nói "cùng `CURRENT_TIMESTAMP`"; JSON của ứng dụng chỉ có mili giây, nên mốc cắt về mili giây để `data.deletedAt`, `deleted_at`, `updated_at` và `metadata.deletedAt` bằng nhau tuyệt đối (XD-07). Không cần Owner.
- Access token cũ của user bị xóa còn dùng được tới `exp` (≤ 15 phút), không có blacklist (ADR 0028 hệ quả); user bị xóa vẫn gọi được API khác bằng token đó cho tới lúc hết hạn (`XD-37`). Cần Owner nếu muốn chặn ngay (sẽ phải tra DB mỗi request).
- Không có rate limit (`429`) tới khi xong 0036: token ADMIN bị lộ có thể xóa hàng loạt.
- Không khôi phục user; username/email bị đốt vĩnh viễn; cân nhắc sau nếu cần.
- Token dùng `expires_at > now`: refresh token đã hết hạn nhưng `revoked_at IS NULL` không bị chạm và không tính vào `revokedSessions` (như đăng xuất, ADR 0020).
