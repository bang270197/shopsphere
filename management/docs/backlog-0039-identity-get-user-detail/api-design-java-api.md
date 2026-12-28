# API design — Identity: chi tiết user `GET /api/v1/users/{id}` (java-api)

**Ticket:** [backlog/0039-identity-get-user-detail-api.md](../../backlog/0039-identity-get-user-detail-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-28
**Compatibility:** new (không đổi endpoint hay hợp đồng cũ; không migration). Hợp đồng gốc: [design](../../decisions/design-get-detail-user.md), chốt thêm ở [ADR 0025](../../decisions/0025-get-user-detail-api-contract.md) (thắng khi mâu thuẫn). Hai `ErrorCode` mới (`INVALID_UUID`, `USER_NOT_FOUND`) là phần bổ sung, không đổi mã cũ.

## Overview
`GET /api/v1/users/{id}` trả chi tiết một tài khoản cho người có quyền `user:read` (ADMIN theo RBAC baseline). Phục vụ UC-1..UC-6 trong [use-case.md](use-case.md). Quyền kiểm bằng claim `perms` của access token, không tra DB mỗi request (ADR 0025 điểm 3). Chỉ đọc: không ghi DB, không ghi sự kiện bảo mật.

## Endpoints / operations

### `GET /api/v1/users/{id}`
- **Purpose:** xem chi tiết một user chưa xóa mềm (mọi trạng thái `ACTIVE|LOCKED|DISABLED`).
- **Auth / permissions:** `Authorization: Bearer <access token>` (chữ ký HS256, `iss`, `aud`, `exp`, `sub` UUID, đúng loại access token) **và** `perms` chứa `user:read`. Bộ xác thực Bearer hiện có đã kiểm `aud`, nên không cần thêm gì ở ticket này. `X-Client-Message-Id` bắt buộc như mọi `/api/**` (thiếu hoặc sai → `400 CLIENT_MESSAGE_ID_INVALID` trước cả 401). Người gọi lấy từ `sub`, không nhận từ client.
- **Request (không body):**

| Tham số | Vị trí | Kiểu | Bắt buộc | Ràng buộc |
|---|---|---|---|---|
| `id` | đường dẫn | UUID | có | đúng `8-4-4-4-12` chữ số hex ASCII, hoa hoặc thường; đọc bằng `StrictUuid` (không nới như `UUID.fromString`, không cắt khoảng trắng); sai → `400 INVALID_UUID` |

  Query thừa (`?id=`, `?status=`...) bị bỏ qua; chỉ dùng `id` của đường dẫn.
- **Response `200`** (header `Cache-Control: no-store`, `X-Request-Id`, `X-Client-Message-Id`):
```json
{
  "success": true,
  "data": {
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "username": "customer01",
    "email": "customer01@example.com",
    "status": "ACTIVE",
    "roles": ["CUSTOMER", "STAFF"],
    "createdAt": "2026-12-20T08:30:00Z",
    "updatedAt": "2026-12-25T08:30:00Z",
    "lastLoginAt": "2026-12-25T06:30:00Z",
    "passwordChangedAt": null
  },
  "timestamp": "2026-12-28T07:22:00.853Z"
}
```

| Trường | Kiểu | Null | Ghi chú |
|---|---|---|---|
| `id` | UUID | không | |
| `username`, `email` | string | không | giữ nguyên hoa/thường đã đăng ký |
| `status` | `ACTIVE`/`LOCKED`/`DISABLED` | không | giá trị cột DB (có thể là `LOCKED` dù `locked_until` đã qua, ADR 0025 điểm 6) |
| `roles` | string[] | không | mã vai trò hiệu lực (liên kết `user_roles` chưa thu hồi **và** vai trò chưa xóa mềm), sắp theo mã; `[]` nếu không có |
| `createdAt`, `updatedAt` | ISO-8601 UTC, hậu tố `Z`, tối đa mili giây | không | `updatedAt` = cột `updated_at` |
| `lastLoginAt` | như trên | có | `null` (khóa vẫn có mặt) nếu chưa từng đăng nhập thành công |
| `passwordChangedAt` | như trên | có | `null` (khóa vẫn có mặt) nếu chưa đổi mật khẩu |

  Không bao giờ có `password_hash`, `failed_login_attempts`, `locked_until`, `deleted_at`, `version`, số điện thoại, họ tên, token, phiên hay audit (record đích chỉ có chín trường; test kiểm cả thân JSON).
- **Lỗi** (dạng bao `{success:false, error:{code,message,details}, timestamp}`, `Cache-Control: no-store`; thứ tự kiểm từ trên xuống):

| Status | Code | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai `X-Client-Message-Id` (không có `no-store`, ADR 0025 điểm 7) |
| 401 | `MISSING_ACCESS_TOKEN` | thiếu header, sai lược đồ, token rỗng |
| 401 | `INVALID_ACCESS_TOKEN` | rác, sai chữ ký, bị sửa, sai `iss`/`aud`, `perms` sai kiểu |
| 401 | `ACCESS_TOKEN_EXPIRED` | hết hạn (chữ ký đúng) |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | refresh token dùng làm Bearer, hoặc thiếu `roles`/`perms` |
| 403 | `FORBIDDEN` | token hợp lệ nhưng `perms` thiếu `user:read`; đến trước 400/404 |
| 400 | `INVALID_UUID` (mới) | `id` sai định dạng; không echo giá trị |
| 405 | `METHOD_NOT_ALLOWED` | method khác `GET` trên `/users/{id}` (và `/users`) khi token hợp lệ **và** có `user:read`; kèm header `Allow: GET`, `Cache-Control: no-store`; không chạm dữ liệu (ADR 0025 điểm 10a) |
| 404 | `USER_NOT_FOUND` (mới) | không có user hoặc đã xóa mềm (cùng một phản hồi) |
| 500 | `INTERNAL_SERVER_ERROR` | lỗi bất ngờ |
| 503 | `SERVICE_UNAVAILABLE` | DB tạm thời không khả dụng |

  **Không có `429`** (hoãn sang ticket 0036; `TOO_MANY_REQUESTS` đã khai báo nhưng chưa dùng).
- **Idempotency / side effects:** GET thuần đọc, an toàn gọi lại.
- **Các method khác** (`POST/PUT/PATCH/DELETE`, ...) trên `/users/{id}` và `/users` (ADR 0025 điểm 10a, Owner chốt 2026-12-28): thứ tự **401 → 403 → 405**. Không token / token sai → mã `401` của token như cũ; token hợp lệ nhưng thiếu `user:read` → `403 FORBIDDEN`; đủ `user:read` → `405 METHOD_NOT_ALLOWED` dạng bao, `Allow: GET`, `Cache-Control: no-store`. `SecurityConfig` mở **mọi method** cho hai matcher `/api/v1/users` và `/api/v1/users/*` bằng `hasAuthority("user:read")` (cả bộ lọc Bearer áp cho mọi method), rồi Spring MVC ném `HttpRequestMethodNotSupportedException` (controller chỉ có `GET`) và `GlobalExceptionHandler` đổi sang `405` dạng bao; người chưa xác thực hay không có quyền không biết route tồn tại. Không có handler ghi nên dữ liệu không đổi. `ErrorCode.METHOD_NOT_ALLOWED` đã có sẵn (không thêm mã mới).
- **Đường dẫn sâu hơn** (`/users/{id}/roles`, `/users/x/y`, `/users/search/x`) vẫn `denyAll`: `401`/`403`, không bao giờ `405` (không lộ route).
- **Ghi nhận phụ:** `HEAD`/`OPTIONS` (không preflight CORS) trên hai đường dẫn này nay đi tiếp tới MVC sau khi qua `401`/`403` như `GET`; không ghi dữ liệu.

## Sequence diagram

```mermaid
sequenceDiagram
  actor A as ADMIN (frontend)
  participant F as CorrelationFilter
  participant B as BearerAuthenticationFilter
  participant S as SecurityConfig (AuthorizationFilter)
  participant C as UserController.getById
  participant V as UserDetailService
  participant R as UserDetailReader (tx read-only)
  participant D as PostgreSQL
  A->>F: GET /api/v1/users/{id}
  F->>F: kiểm X-Client-Message-Id (sai: 400)
  F->>B: tiếp
  B->>B: verifyClaims: chữ ký, iss, aud, exp, sub, perms (sai: 401)
  B->>S: Authentication(userId, authorities = perms)
  S->>S: hasAuthority(user:read)? (không: 403 FORBIDDEN)
  S->>C: tiếp (mọi method; method không phải GET: MVC ném HttpRequestMethodNotSupportedException -> 405 METHOD_NOT_ALLOWED + Allow: GET, không vào controller)
  C->>C: MDC userId; StrictUuid.parse(id) (sai: 400 INVALID_UUID)
  C->>V: getById(uuid) [@PreAuthorize user:read]
  V->>R: read(uuid)
  R->>D: select users where id = ? and deleted_at is null
  D-->>R: User | rỗng (rỗng: 404 USER_NOT_FOUND)
  R->>D: select distinct r.code from user_roles x roles (hiệu lực) order by code
  D-->>R: List<String>
  R-->>V: UserDetailResponse (MapStruct)
  V-->>C: UserDetailResponse
  C-->>A: 200 {data} + Cache-Control: no-store (finally: xóa MDC userId)
  Note over V,A: DB tạm lỗi -> 503 SERVICE_UNAVAILABLE; lỗi khác -> 500
```

## Data model
Không có bảng, cột hay migration mới; V1–V4 không đổi. Đọc `identity.users`, `identity.user_roles`, `identity.roles`:

```mermaid
erDiagram
  USERS ||--o{ USER_ROLES : "user_id (live: deleted_at IS NULL)"
  ROLES ||--o{ USER_ROLES : "role_id (live: deleted_at IS NULL)"
  USERS { uuid id PK
    varchar username
    varchar email
    varchar status
    timestamptz created_at
    timestamptz updated_at
    timestamptz last_login_at
    timestamptz password_changed_at
    timestamptz deleted_at }
  USER_ROLES { uuid id PK
    uuid user_id FK
    uuid role_id FK
    timestamptz deleted_at }
  ROLES { uuid id PK
    varchar code
    timestamptz deleted_at }
```

Truy vấn (khóa chính, nhanh):
```sql
select u.* from identity.users u where u.id = :id and u.deleted_at is null;      -- findByIdAndDeletedAtIsNull
select distinct r.code from identity.users u, identity.user_roles ur, identity.roles r
where u.id = :id and u.deleted_at is null and ur.user_id = u.id and ur.deleted_at is null
  and r.id = ur.role_id and r.deleted_at is null order by r.code;                 -- RoleRepository.findEffectiveCodesByUserId
```
Hai truy vấn nằm trong một transaction chỉ đọc nên tài khoản và vai trò nhất quán. Không N+1 (một user).

## Error model
Dùng chung `ApiResponse`/`ErrorCode` (ADR 0015); hai mã mới đặt **sau** `NOT_FOUND`/`VALIDATION_ERROR` trong enum để lỗi 404/400 của framework vẫn quy về mã cũ (test `UserDetailErrorCodeTest.frameworkFallbackCodesStayFirst`). 401/403 do `SecurityConfig` ghi trực tiếp; `INVALID_UUID`, `USER_NOT_FOUND`, 500, 503 do `GlobalExceptionHandler` (qua `ApiException`). `no-store` của lỗi do Spring Security thêm (`no-cache, no-store, max-age=0, must-revalidate`) khi controller không đặt.

## Third-party integrations
N/A.

## Traceability — use case → operation → test
Tất cả test tích hợp chạy HTTP thật (`RealHttp`) trên Postgres 16 (Testcontainers) trong `backend/src/test/java/com/shopsphere/`: `identity/UserDetailApiIntegrationTest.java` (API), `identity/UserDetailMdcCleanupIntegrationTest.java` (MDC), `identity/repository/UserDetailRepositoryTest.java` (repo), `common/security/UserDetailSecurityTest.java` (bảo mật + ràng buộc đường dẫn, MockMvc).

| UC / TC | Hành vi | Test (`file:line`, tên method) | Kết quả |
|---|---|---|---|
| UC-1 / UD-01, 16, 17, 21 | 200, chín trường, giá trị khớp DB, UTC, không trường nhạy cảm, `no-store` | `UserDetailApiIntegrationTest:178 adminGets200WithContractFields`, `UserDetailSecurityTest:117 userReadAndValidUuidReturns200`, `UserDetailMapperTest:23 mapsContractFields`, `:64 responseHasExactlyContractComponents`, `UserDetailRepositoryTest:63 readsTimestampsIncludingNulls` | pass |
| UD-02, UD-03 | LOCKED, DISABLED vẫn 200 | `UserDetailApiIntegrationTest:215 lockedAndDisabledReturn200`, `UserDetailRepositoryTest:80 lockedAndDisabledAreFound`, `UserDetailReaderTest:56 lockedAndDisabledAreReturned` | pass |
| UD-12 | nhiều vai trò | `UserDetailApiIntegrationTest:232 multipleRolesReturned`, `UserDetailReaderTest:43 returnsDetailWithRoles` | pass |
| UD-13 | `roles: []` | `UserDetailApiIntegrationTest:246 noRolesAndNullTimestamps`, `UserDetailReaderTest:77 noRolesIsEmptyList`, `UserDetailMapperTest:52 emptyRolesAndNullTimestamps` | pass |
| UD-14, UD-15 | `lastLoginAt`, `passwordChangedAt` null (khóa có mặt) | `UserDetailApiIntegrationTest:246 noRolesAndNullTimestamps`, `UserDetailRepositoryTest:63` | pass |
| UD-20 | vai trò xóa mềm / liên kết thu hồi | `UserDetailApiIntegrationTest:261 deletedRoleOrRevokedAssignmentIsIgnored`, `UserDetailRepositoryTest:99 effectiveRolesIgnoreRevokedAndDeleted` | pass |
| UC-5 / UD-04 | thiếu token | `UserDetailApiIntegrationTest:281 missingTokenIs401`, `UserDetailSecurityTest:130 missingTokenIs401` | pass |
| UD-05 | token rác/sai chữ ký | `UserDetailApiIntegrationTest:292 garbageTokenIs401`, `UserDetailSecurityTest:138 garbageTokenIs401` | pass |
| UD-06, UD-07 | hết hạn, sai loại | `UserDetailApiIntegrationTest:302 expiredAndWrongTypeTokens` | pass |
| UC-4 / UD-08 | 403 không lộ dữ liệu | `UserDetailApiIntegrationTest:314 tokenWithoutUserReadIs403AndLeaksNothing`, `UserDetailSecurityTest:145 tokenWithoutUserReadIs403` | pass |
| UD-18 | 403 trước 400/404 | `UserDetailApiIntegrationTest:329 forbiddenBeforeUuidAndNotFound`, `UserDetailSecurityTest:155 forbiddenComesBeforeUuidAndNotFound` | pass |
| UD-19 | 401 trước UUID | `UserDetailApiIntegrationTest:281 missingTokenIs401` (id `abc`), `UserDetailSecurityTest:163 missingTokenComesBeforeUuid` | pass |
| UD-22 | thiếu `X-Client-Message-Id` → 400 trước 401 | `UserDetailApiIntegrationTest:340 missingClientMessageIdIs400BeforeAuth` | pass |
| UD-29 | token ADMIN còn hạn của user bị khóa vẫn 200 (ghi nhận) | `UserDetailApiIntegrationTest:353 tokenOfLockedAdminStillWorksUntilExpiry` | pass |
| UC-2 / UD-09, UD-24 | `id` sai → `400 INVALID_UUID`, không echo | `UserDetailApiIntegrationTest:375 malformedIdIs400` (10 giá trị), `UserDetailSecurityTest:171 malformedIdIs400WithoutEcho` (7), `StrictUuidTest:33 rejectsMalformed` (17) | pass |
| UD-24 | `%00`, `%2F`, `..`, `%ff`... không 200/5xx | `UserDetailApiIntegrationTest:389 exoticIdsNeverReach500Or200` | pass |
| UD-24 | UUID chữ hoa hợp lệ | `UserDetailApiIntegrationTest:404 upperCaseUuidIsAccepted`, `UserDetailSecurityTest:183 upperCaseUuidIsAccepted`, `StrictUuidTest:19 acceptsLowerAndUpperCase` | pass |
| UC-3 / UD-10 | không tồn tại → 404 | `UserDetailApiIntegrationTest:415 unknownIdIs404`, `UserDetailSecurityTest:192 notFoundIs404Envelope`, `UserDetailReaderTest:67 missingUserIs404AndSkipsRoleQuery` | pass |
| UD-11 | xóa mềm → 404 y hệt không tồn tại | `UserDetailApiIntegrationTest:426 softDeletedUserIs404`, `UserDetailRepositoryTest:90 missingAndSoftDeletedAreEmpty` | pass |
| UD-25 | query thừa bị bỏ qua | `UserDetailApiIntegrationTest:439 extraQueryParametersAreIgnored`, `UserDetailSecurityTest:200 extraQueryParametersAreIgnored` | pass |
| UD-23 | method khác / đường dẫn sâu bị từ chối, dữ liệu không đổi | `UserDetailApiIntegrationTest:454 otherMethodsAreDeniedAndDataUnchanged`, `UserDetailSecurityTest:211 otherMethodsAndDeeperPathsAreDenied`, `UserListSecurityTest otherMethodsAreStillDenied` | pass |
| UC-6 / UD-26 | 503 / 500 không lộ chi tiết | `UserDetailApiIntegrationTest:474 databaseFailuresAre503Or500WithoutDetails`, `UserDetailServiceTest:54 transientInfrastructureFailureBecomes503`, `:68 otherFailuresPropagateUnchanged` | pass |
| UD-27 | log không có token/Authorization/email/username/id sai (ngoài dòng truy cập chung); có `userId` | `UserDetailApiIntegrationTest:495 logsNeverContainTokensEmailsOrBadIds` | pass |
| — | `userId` MDC được dọn (kể cả sau 404, 400, 401) | `UserDetailMdcCleanupIntegrationTest:51 userIdIsClearedAfterEveryDetailRequest` | pass |
| — | quyền khai báo khớp `PermissionCode.USER_READ`; transaction chỉ đọc | `UserDetailServiceTest:77 preAuthorizeMatchesPermissionCode`, `UserDetailReaderTest:86 readIsReadOnlyTransactional` | pass |
| — | hai `ErrorCode` mới (400, 404, tiếng Việt, thứ tự) | `UserDetailErrorCodeTest:14, :25, :36` | pass |
| UD-30..33 | method sai: có `user:read` → 405 + `Allow: GET` + bao + no-store; không token → 401; thiếu quyền → 403; id sai + method sai → 405 | `UserDetailSecurityTest wrongMethodWithUserReadIs405WithAllow`, `wrongMethodWithoutTokenIs401`, `wrongMethodWithoutUserReadIs403`, `wrongMethodWithMalformedIdIs405`; `UserDetailApiIntegrationTest otherMethodsAreDeniedAndDataUnchanged` | pass |
| UD-34 | đường dẫn sâu hơn không lộ 405 (mọi method) | `UserDetailSecurityTest deeperPathsAreDeniedNever405` | pass |
| UD-35 | `/users` (0038): 405 + `Allow: GET` / 403 / 401 | `UserListSecurityTest wrongMethodsFollow401Then403Then405`, `UserListApiIntegrationTest otherMethodsAndSubPathsAreDenied` | pass |
| UD-28 | kiến trúc: module boundary, controller extends `BaseController`; 0038 không hồi quy | `ModuleBoundaryTest` (3), `ControllerRulesTest` (4), `UserListApiIntegrationTest`, `UserListSecurityTest`, `SecurityEnvelopeTest` | pass |

## Compatibility & migration
Không đổi endpoint cũ, không migration. `SecurityConfig` thêm matcher `/api/v1/users/*` (một đoạn) vào bộ lọc Bearer và `hasAuthority("user:read")`; từ bổ sung 405 (2026-12-28) matcher của `/users` và `/users/*` áp cho **mọi method** (method sai → 405 + `Allow: GET` thay cho 401); đường dẫn sâu hơn vẫn `denyAll`. `UserController` thêm một method và một dependency (`UserDetailService`); test slice `@WebMvcTest` cần `@MockitoBean UserDetailService` (đã thêm vào `SecurityEnvelopeTest`, `UserListSecurityTest`). Test hồi quy 0038 sửa một điểm: `UserListSecurityTest.otherMethodsAreStillDenied` trước đây khẳng định `GET /users/{uuid}` bị từ chối; nay `GET /users/{uuid}/roles` (sâu hơn) thay thế.

## Assumptions & open questions
1. **Audience:** `AccessTokenVerifier` đã kiểm `aud` (ADR 0020), nên điểm "audience" của design được thỏa; không cần thêm (ADR 0025 điểm 4 không phát sinh). Không thêm vào `CANDIDATES.md`.
2. **`405` vs `401` (đã giải quyết):** Owner chốt 2026-12-28 (ADR 0025 điểm 10a): method sai trả `405 METHOD_NOT_ALLOWED` + `Allow: GET` khi đủ quyền, thứ tự 401 → 403 → 405. Điểm 10b: `500` thay vì `503` khi DB dừng thật (QA F-1) được chấp nhận, không sửa.
3. **`id` thô bị từ chối ở container:** `%00` và vài dạng mã hóa lạ bị Tomcat trả trang HTML `400` (không có bao, không có `X-Request-Id`); thuộc giới hạn container, ghi lại, không sửa.
4. **Log truy cập:** `CorrelationFilter` ghi đường dẫn thô của mọi request, nên `id` sai (do người gọi đã qua xác thực `user:read` gửi) xuất hiện ở dòng truy cập `GET /api/v1/users/<id> -> 400`; hành vi chung của mọi endpoint, ngoài phạm vi. Thông điệp lỗi trả client và mọi logger khác không chứa giá trị đó.
5. **MDC trong log lỗi:** `userId` chỉ có trên các dòng log trong lúc controller chạy (service); dòng `GlobalExceptionHandler` cho 400/404 được ghi sau khi controller dọn MDC nên không mang `userId` (cùng mẫu 0038).
6. Quyền theo claim nên thu hồi `user:read` hoặc khóa ADMIN chỉ có hiệu lực sau tối đa 15 phút (ADR 0025 hệ quả); chưa có rate limiting (0036).
7. `status` trả theo cột DB: user khóa tạm đã qua `locked_until` vẫn hiện `LOCKED` tới lần đăng nhập kế (ADR 0025 điểm 6).
8. UD-26 (DB lỗi) kiểm bằng giả lập `DataAccessResourceFailureException` ở repository (spy), chưa dừng container thật.

## Verification
Xem mục Outcome trong ticket (số test, `BUILD SUCCESS`, `curl` thật trên Postgres 16).
