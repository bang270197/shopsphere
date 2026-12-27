# API design — Identity: người dùng hiện tại `GET /api/v1/auth/me` (java-api)

**Ticket:** [backlog/0033-identity-auth-me-api.md](../../backlog/0033-identity-auth-me-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-25
**Compatibility:** new (endpoint mới). Thay đổi hành vi nhỏ: `GET /api/v1/auth/me` trước đây `401 UNAUTHORIZED` (denyAll), nay là endpoint thật. Mã lỗi mới `ACCOUNT_NOT_ACTIVE` (403). Không migration, không biến môi trường mới.

## Overview
Trả hồ sơ, trạng thái và vai trò hiện hành của người dùng trong `sub`. Hợp đồng chốt ở [ADR 0021](../../decisions/0021-auth-me-api-contract.md); dùng lại bộ xác thực Bearer của ADR 0020 (mở rộng matcher).

## Endpoints

### `GET /api/v1/auth/me`
- **Auth:** `Authorization: Bearer <access token>`. Không cần vai trò cụ thể. Trạng thái tài khoản do **service** kiểm, không phải bộ lọc (logout vẫn dùng được với user khóa).
- **Header bắt buộc:** `X-Client-Message-Id` (thiếu/sai → `400 CLIENT_MESSAGE_ID_INVALID`, trước 401). Không body. `userId` trong query/header/body bị bỏ qua.
- **Response `200`:**
```json
{ "success": true,
  "data": { "id": "3090a844-9e2b-40cc-bf6c-f542d67dddc0", "username": "demo_user01", "email": "demo01@example.com",
            "status": "ACTIVE", "roles": ["CUSTOMER", "STAFF"],
            "createdAt": "2026-12-25T07:31:20.173Z", "lastLoginAt": "2026-12-25T07:31:20.273Z" },
  "timestamp": "2026-12-25T07:31:20.400Z" }
```
  Header: `Cache-Control: no-store`, `X-Request-Id`, `X-Client-Message-Id`. Thời gian UTC ISO-8601 cắt mili giây (chung toàn API). `lastLoginAt` là `null` nếu chưa từng đăng nhập; `roles` là `[]` nếu chưa có vai trò, sắp theo `code`. Chỉ đúng bảy trường này; không có `password_hash`, `failed_login_attempts`, `locked_until`, `deleted_at`, `version`, `permissions`, token, cookie.
- **Lỗi** (bao ADR 0015, thông điệp tiếng Việt, `details` là `{}`; mọi 401/403 đều `Cache-Control: no-store` do Spring Security):

| HTTP | `error.code` | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai mã tương quan |
| 401 | `MISSING_ACCESS_TOKEN` | không có Bearer / token rỗng |
| 401 | `INVALID_ACCESS_TOKEN` | sai chữ ký, `alg=none`, rác, sai `iss`/`aud`, thiếu `sub`/`exp`, `sub` không phải UUID; **hoặc không có bản ghi user** |
| 401 | `ACCESS_TOKEN_EXPIRED` | chữ ký đúng, `exp <= now` |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | refresh token (chuỗi đục) hoặc JWT không phải access token |
| 403 | `ACCOUNT_NOT_ACTIVE` (mới) | `deleted_at` khác null (mọi status) hoặc `status` ∈ {`LOCKED`,`DISABLED`} |
| 500 | `INTERNAL_SERVER_ERROR` | lỗi bất ngờ; không lộ chi tiết |
| 503 | `SERVICE_UNAVAILABLE` | DB tạm thời không dùng được (mở transaction, mất kết nối, timeout) |

  Phương thức khác (POST/PUT/PATCH/DELETE) tới `/auth/me` không phải 200 (`denyAll`: 401 khi không có xác thực). `429` ngoài phạm vi. Khóa do đăng nhập sai đặt `status = LOCKED` cùng `locked_until` nên nhận **403 `ACCOUNT_NOT_ACTIVE`** như mọi user LOCKED (ADR 0021 mục Điều chỉnh; điểm 2 cũ bị thay).
- **Side effects:** không (chỉ đọc, không ghi sự kiện bảo mật). `userId` vào MDC cho log của lượt này, dọn trong `finally`; log thành công chỉ có thông điệp cố định + `userId`, không email, không token.

## Flowchart (quyết định)
```mermaid
flowchart TD
  A[GET /auth/me] --> B{Mã tương quan hợp lệ?}
  B -- không --> B1[400]
  B -- có --> C{Bearer hợp lệ? AccessTokenVerifier}
  C -- không --> C1[401 theo mã token]
  C -- có --> D[CurrentUserReader: findByIdIncludingDeleted]
  D -- không có --> D1[401 INVALID_ACCESS_TOKEN]
  D -- có --> E{deletedAt null và ACTIVE?}
  E -- không --> E1[403 ACCOUNT_NOT_ACTIVE]
  E -- có --> F[findEffectiveCodesByUserId]
  F --> G[200 + no-store]
```

## Sequence diagram
```mermaid
sequenceDiagram
  actor U as Client
  participant CF as CorrelationFilter
  participant BF as BearerAuthenticationFilter
  participant V as AccessTokenVerifier
  participant C as AuthController
  participant S as AuthCurrentUserService
  participant R as CurrentUserReader (tx readOnly)
  participant D as Postgres
  U->>CF: GET /api/v1/auth/me (Bearer, X-Client-Message-Id)
  CF->>BF: hợp lệ (sai: 400)
  BF->>V: verify(token)
  alt token lỗi
    V-->>U: 401 (MISSING / INVALID / EXPIRED / UNSUPPORTED)
  else hợp lệ
    V-->>BF: userId (sub)
    BF->>C: SecurityContext(userId)
    C->>C: MDC userId
    C->>S: getCurrentUser(userId)
    S->>R: read(userId)
    R->>D: BEGIN READ ONLY
    R->>D: SELECT * FROM identity.users WHERE id = :id (không lọc deleted_at)
    alt không có bản ghi
      R-->>U: 401 INVALID_ACCESS_TOKEN
    else deleted_at != null hoặc status != ACTIVE
      R-->>U: 403 ACCOUNT_NOT_ACTIVE
    else
      R->>D: SELECT DISTINCT r.code ... ORDER BY r.code
      R->>D: COMMIT
      R-->>S: CurrentUserResponse
      S-->>C: data
      C-->>U: 200 + Cache-Control no-store
    end
  end
  Note over S,D: lỗi hạ tầng tạm thời: 503; lỗi khác: 500
```

## Data model
Không migration (V1–V4 nguyên vẹn, `git diff` rỗng). Đọc `identity.users`, `identity.user_roles`, `identity.roles`. Thêm `UserRepository.findByIdIncludingDeleted(id)` (native `select * from identity.users where id = :id`; cần native vì `@SQLRestriction("deleted_at IS NULL")` trên `User` làm JPQL không thấy tài khoản đã xóa). Vai trò dùng lại `RoleRepository.findEffectiveCodesByUserId` (một câu JPQL join `User`/`UserRole`/`Role`, lọc `deleted_at` của cả ba, `ORDER BY r.code`, không N+1). Entity mới: không.

## Error model
`ErrorCode.ACCOUNT_NOT_ACTIVE` (403, thông điệp tiếng Việt không lộ lý do cụ thể) đặt **sau** `FORBIDDEN` để lỗi 403 của framework vẫn ra `FORBIDDEN`. Các mã 401 dùng lại từ ADR 0020.

## Cấu trúc code
- `common/security`: `SecurityConfig` thêm `.requestMatchers(GET, "/api/v1/auth/me").authenticated()` và matcher của `BearerAuthenticationFilter` là `OrRequestMatcher(POST logout, GET me)`; phần còn lại giữ `denyAll`. Bộ lọc không tra DB.
- `identity`: `AuthController.me` (`@GetMapping("/me")`, `@AuthenticationPrincipal UUID`), `AuthCurrentUserService` (không transactional; lỗi hạ tầng tạm thời → 503), `CurrentUserReader` (`@Transactional(readOnly = true)`), `CurrentUserMapper` (MapStruct), `CurrentUserResponse` (record).
- Lệch nhỏ so với ticket: tách `CurrentUserReader` khỏi service theo mẫu `LogoutWriter` để lỗi mở/commit transaction cũng thành 503.

## Third-party integrations
N/A.

## Traceability — use case → test case → test
| Use case | Test case | Test |
|---|---|---|
| UC-1 | ME-01, 18, 19 | `AuthMeApiIntegrationTest.activeUserGets200WithContractFields`; `CurrentUserMapperTest`; `CurrentUserReaderTest.activeUserReturnsProfileWithRoles` |
| UC-1 | ME-12 | `userLockedByRealLoginFailuresGets403` (khóa qua API login thật); `CurrentUserReaderTest.lockedByLoginFailuresIsNotActive` |
| UC-1 | ME-13 | `rolesComeFromDatabaseNotFromJwt` |
| UC-1 | ME-14, 15, 16, 17 | `revokedMappingAndDeletedRoleAreNotListed`, `emptyRolesSortedRolesAndNullLastLogin`; `CurrentUserRepositoryTest` (`rolesAreSortedByCodeAndEmptyWhenNone`, `revokedMappingAndDeletedRoleAreExcluded`); `CurrentUserMapperTest.nullLastLoginAndEmptyRoles` |
| UC-1 | ME-20 | `clientSuppliedUserIdIsIgnored` |
| UC-2 | ME-08 | `unknownUserIs401InvalidNot404`; `CurrentUserReaderTest.unknownUserIsInvalidAccessToken`; `CurrentUserRepositoryTest.unknownIdIsEmpty` |
| UC-2 | ME-09, 10, 11 | `lockedAndDisabledUsersAre403`, `softDeletedUserIs403ForAnyStatus`; `CurrentUserReaderTest` (`lockedAndDisabledAreNotActive`, `softDeletedIsNotActiveForAnyStatus`); `CurrentUserRepositoryTest.findsSoftDeletedUserUnlikeRestrictedQueries`; `AccountNotActiveErrorCodeTest` |
| UC-3 | ME-02..07 | `missingOrNonBearerIs401Missing`, `tamperedAndGarbageTokensAre401Invalid`, `expiredTokenIs401Expired`, `wrongIssuerAudienceOrBrokenSubAre401Invalid`, `nonAccessTokensAre401UnsupportedType` |
| UC-3 | ME-21 | `databaseFailuresAre503Or500WithoutDetails`; `AuthCurrentUserServiceTest` |
| UC-3 | ME-22 | `missingOrBadClientMessageIdIs400BeforeAuth` |
| Chung | ME-23 | `assertError` (cấu trúc bao, tiếng Việt, `no-store`) dùng trong mọi test 401/403 của `AuthMeApiIntegrationTest` |
| Chung | ME-24, 25 | `otherMethodsNeverSucceed`, `otherEndpointsStayUnchanged`; `SecurityEnvelopeTest`, `LogoutApiIntegrationTest`, `LoginApiIntegrationTest`; ArchUnit (`ControllerRulesTest`, `LoggingRulesTest`, `ModuleBoundaryTest`) |
| Chung | ME-26 | `logsNeverContainTokensOrEmailButCarryUserId`; `MeMdcCleanupIntegrationTest` |

## Compatibility & migration
- Không đổi cấu hình, biến môi trường hay schema. Frontend (ngoài phạm vi): gửi Bearer; 401 → refresh/đăng nhập lại; `403 ACCOUNT_NOT_ACTIVE` → xóa trạng thái đăng nhập và báo tài khoản không hoạt động.
- Rollback: gỡ dòng `authenticated()` cho `/me` và matcher tương ứng khỏi `SecurityConfig`; không có thay đổi schema.

## Assumptions & open questions
- `status = LOCKED` do ADMIN khóa tay hoặc do đăng nhập sai (kèm `locked_until`, ADR 0019) đều bị `403 ACCOUNT_NOT_ACTIVE` ở `/me` (ADR 0021 mục Điều chỉnh, Owner chốt 2026-12-25).
- Vai trò trong JWT có thể lệch với DB tối đa 15 phút; chỉ `/me` phản ánh ngay (design mục 8.2, MVP).
- Rate limiting, thu hồi access token ngay, `@PreAuthorize`, `PUT /me`, frontend: ngoài phạm vi.

## Verification
`sh ./mvnw -B clean verify`: 967 test, 0 lỗi, `BUILD SUCCESS`; chạy ứng dụng trên Postgres 16 thật, `curl` đăng ký, đăng nhập, `/me` 200; thêm vai trò bằng `psql` thì `/me` thấy ngay; LOCKED, DISABLED, xóa mềm → 403; khóa tạm → 200; thiếu/sai token → 401; log không chứa token hay email.
