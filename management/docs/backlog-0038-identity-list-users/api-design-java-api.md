# API design — Identity: danh sách user `GET /api/v1/users` (java-api)

**Ticket:** [backlog/0038-identity-list-users-api.md](../../backlog/0038-identity-list-users-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-28
**Compatibility:** new (không đổi endpoint hay hợp đồng cũ; không migration). Hợp đồng gốc: [design List Users](../../decisions/ShopSphere_List_Users_API_Design_v1.0.md), chốt thêm ở [ADR 0024](../../decisions/0024-list-users-api-contract.md) (thắng khi mâu thuẫn).

## Overview
`GET /api/v1/users` trả một trang tài khoản cho người có quyền `user:read` (ADMIN theo RBAC baseline). Phục vụ UC-1..UC-7 trong [use-case.md](use-case.md). Quyền kiểm bằng claim `perms` của access token, không tra DB mỗi request (ADR 0024 điểm 1). Chỉ đọc: không ghi DB, không ghi sự kiện bảo mật.

## Endpoints / operations

### `GET /api/v1/users`
- **Purpose:** liệt kê user có phân trang, tìm theo username/email, lọc theo trạng thái và vai trò.
- **Auth / permissions:** `Authorization: Bearer <access token>` (chữ ký HS256, `iss`, `aud`, `exp`, `sub` UUID, đúng loại access token) **và** `perms` chứa `user:read`. Header `X-Client-Message-Id` bắt buộc như mọi `/api/**` (thiếu hoặc sai → `400 CLIENT_MESSAGE_ID_INVALID` trước cả 401).
- **Request (query, không body):**

| Tham số | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|---|---|---|---|---|
| `page` | integer | không | `0` | số thập phân ASCII (`^-?[0-9]{1,10}$`, trong phạm vi int), `>= 0`; `0x1`, `+1`, `1.5`, `1e2` → 400 |
| `size` | integer | không | `20` | như trên, `1..100` |
| `keyword` | string | không | — | cắt khoảng trắng hai đầu (cả khoảng trắng Unicode); rỗng sau khi cắt = không tìm; tối đa **100 ký tự** (code point) sau khi cắt, 101 trở lên → `400`; không chứa NUL; "chứa", không phân biệt hoa/thường, trên `username` **hoặc** `email`; `%`, `_`, `\` là ký tự thường |
| `status` | enum | không | — | đúng `ACTIVE`, `LOCKED`, `DISABLED` (chữ hoa); lọc theo cột `users.status` (ADR 0024 điểm 3); rỗng/khoảng trắng = không lọc; mọi giá trị khác (kể cả `active`, `DELETED`) → 400 |
| `role` | enum | không | — | đúng `ADMIN`, `STAFF`, `CUSTOMER` (chữ hoa); rỗng = không lọc; khác → 400 |

  Tham số lạ (`sort`, `orderBy`, ...) bị bỏ qua. Sắp xếp cố định `createdAt DESC, id DESC`.
- **Response `200`** (header `Cache-Control: no-store`, `X-Request-Id`, `X-Client-Message-Id`):
```json
{
  "success": true,
  "data": {
    "items": [
      {
        "id": "550e8400-e29b-41d4-a716-446655440000",
        "username": "customer01",
        "email": "customer01@example.com",
        "status": "ACTIVE",
        "roles": ["CUSTOMER"],
        "createdAt": "2026-12-20T08:30:00.000Z",
        "lastLoginAt": null
      }
    ],
    "pagination": {"page": 0, "size": 20, "totalElements": 125, "totalPages": 7, "hasNext": true, "hasPrevious": false}
  },
  "timestamp": "2026-12-28T02:00:00.000Z"
}
```

| Trường item | Kiểu | Null | Ghi chú |
|---|---|---|---|
| `id` | UUID | không | |
| `username`, `email` | string | không | giữ nguyên hoa/thường đã đăng ký |
| `status` | `ACTIVE`/`LOCKED`/`DISABLED` | không | giá trị cột DB (có thể là `LOCKED` dù `locked_until` đã qua) |
| `roles` | string[] | không | mã vai trò còn hiệu lực (liên kết chưa thu hồi **và** vai trò chưa xóa mềm), sắp theo mã; rỗng nếu không có |
| `createdAt` | ISO-8601 UTC, mili giây, hậu tố `Z` | không | |
| `lastLoginAt` | như trên | có | `null` (khóa vẫn có mặt) nếu chưa từng đăng nhập thành công |

  `pagination`: `page` (từ 0), `size`, `totalElements` (sau mọi bộ lọc, long), `totalPages` (`0` khi không kết quả), `hasNext = page + 1 < totalPages`, `hasPrevious = page > 0`. Trang vượt cuối: `200`, `items: []`, `totalElements` đúng, `hasPrevious: true`. Không bao giờ có `password_hash`, `failed_login_attempts`, `locked_until`, `deleted_at`, `updatedAt`, số điện thoại, họ tên hay audit.
- **Lỗi** (dạng bao `{success:false, error:{code,message,details}, timestamp}`, `Cache-Control: no-store`):

| Status | Code | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai `X-Client-Message-Id` |
| 400 | `VALIDATION_ERROR` | `page`/`size` sai, `status`/`role` sai, `keyword` chứa NUL hoặc dài hơn 100 ký tự sau khi cắt; `details` = `{trường: thông điệp chung}`, không echo giá trị |
| 401 | `MISSING_ACCESS_TOKEN` | thiếu header, sai lược đồ, token rỗng |
| 401 | `INVALID_ACCESS_TOKEN` | rác, sai chữ ký, bị sửa, sai `iss`/`aud`, `perms` sai kiểu |
| 401 | `ACCESS_TOKEN_EXPIRED` | hết hạn (chữ ký đúng) |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | refresh token dùng làm Bearer, hoặc thiếu `roles`/`perms` |
| 403 | `FORBIDDEN` | token hợp lệ nhưng `perms` thiếu `user:read`; đến trước validation 400 |
| 500 | `INTERNAL_SERVER_ERROR` | lỗi bất ngờ |
| 503 | `SERVICE_UNAVAILABLE` | DB tạm thời không khả dụng |

  **Không có `429`** (hoãn sang ticket 0036; `TOO_MANY_REQUESTS` chưa dùng nên hợp đồng không đổi).
- **Idempotency / side effects:** GET thuần đọc, an toàn gọi lại. **Ordering:** cố định, ổn định giữa các trang (id làm tiêu chí phụ). **Pagination:** offset (`page`,`size`); `page * size` vượt `int` thì chỉ đếm tổng và trả `items: []`.
- **Các method khác trên `/api/v1/users`** (POST/PUT/DELETE/PATCH) và `/api/v1/users/{id}` vẫn `denyAll` (401/403): chưa có API nào khác ở ticket này.

## Sequence diagram

```mermaid
sequenceDiagram
  actor A as ADMIN (frontend)
  participant F as CorrelationFilter
  participant B as BearerAuthenticationFilter
  participant S as SecurityConfig (AuthorizationFilter)
  participant C as UserController
  participant L as UserListService
  participant R as UserListReader (tx read-only)
  participant D as PostgreSQL
  A->>F: GET /api/v1/users?page&size&keyword&status&role
  F->>F: kiểm X-Client-Message-Id (sai: 400)
  F->>B: tiếp
  B->>B: verifyClaims: chữ ký, iss, aud, exp, sub, perms (sai: 401)
  B->>S: Authentication(userId, authorities = perms)
  S->>S: hasAuthority(user:read)? (không: 403 FORBIDDEN)
  S->>C: tiếp
  C->>C: bind + validate UserListQuery (sai: 400 VALIDATION_ERROR)
  C->>L: list(query) [@PreAuthorize user:read]
  L->>R: read(query)
  R->>D: select users (Specification) order by created_at desc, id desc + count
  D-->>R: Page<User>
  R->>D: select user_roles x roles where user_id in (...) (một truy vấn)
  D-->>R: UserRoleCode[]
  R-->>L: PagedResponse
  L-->>C: PagedResponse
  C-->>A: 200 {items, pagination} + Cache-Control: no-store
  Note over L,A: DB tạm lỗi -> 503 SERVICE_UNAVAILABLE; lỗi khác -> 500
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
    timestamptz last_login_at
    timestamptz deleted_at }
  USER_ROLES { uuid id PK
    uuid user_id FK
    uuid role_id FK
    timestamptz deleted_at }
  ROLES { uuid id PK
    varchar code
    timestamptz deleted_at }
```

Truy vấn chính (do Hibernate sinh từ `UserSpecifications`):
```sql
select u.* from identity.users u
where u.deleted_at is null
  and (lower(u.username) like :pattern escape '\' or lower(u.email) like :pattern escape '\')   -- nếu có keyword
  and u.status = :status                                                                         -- nếu có status
  and exists (select 1 from identity.user_roles ur, identity.roles r                             -- nếu có role
              where ur.user_id = u.id and ur.deleted_at is null and r.id = ur.role_id
                and r.deleted_at is null and r.code = :role)
order by u.created_at desc, u.id desc offset :offset rows fetch first :size rows only;
-- cộng một câu count(*) cùng điều kiện; rồi một câu lấy vai trò của cả trang:
select ur.user_id, r.code from identity.user_roles ur, identity.roles r
where ur.user_id in (:ids) and ur.deleted_at is null and r.id = ur.role_id and r.deleted_at is null order by r.code;
```
**Chỉ mục:** `lower(username) like '%...%'` và `lower(email) like '%...%'` không dùng được chỉ mục B-tree (`ux_users_*_lower`); với bảng nhỏ không đáng kể, với bảng lớn nên cân nhắc `pg_trgm` (GIN) và chỉ mục `(created_at desc, id desc)`. Đây là việc của một migration riêng, **chưa làm** theo luật ticket (xem Outcome).

## Error model
Dùng chung `ApiResponse`/`ErrorCode` (ADR 0015); không `ErrorCode` mới. Lỗi 401/403 do `SecurityConfig` ghi trực tiếp (entry point / access denied handler), 400/500/503 do `GlobalExceptionHandler`. `VALIDATION_ERROR.details` chỉ có tên trường (`page`, `size`, `status`, `role`, `keyword`) với thông điệp chung "Dữ liệu không hợp lệ".

## Third-party integrations
N/A.

## Traceability — use case → operation → test
Tất cả test tích hợp chạy HTTP thật (`RealHttp`) trên Postgres 16 (Testcontainers) trong `backend/src/test/java/com/shopsphere/`: `identity/UserListApiIntegrationTest.java` (API), `identity/repository/UserListRepositoryTest.java` (repo), `common/security/UserListSecurityTest.java` (bảo mật, MockMvc).

| UC / TC | Hành vi | Test (`file:line`, tên method) | Kết quả |
|---|---|---|---|
| UC-1 / UL-01, 23, 24 | 200, bảy trường, không trường nhạy cảm, `no-store` | `UserListApiIntegrationTest:200 adminGets200WithContractFields` | pass |
| UC-1 / UL-01 (đầu-cuối) | login thật: ADMIN 200, CUSTOMER 403 | `UserListApiIntegrationTest:233 realLoginTokensAdminOkCustomerForbidden` | pass |
| UL-06 | mặc định page 0/size 20, sáu trường pagination, không N+1 | `UserListApiIntegrationTest:256 defaultsAreFirstPageOfTwenty` | pass |
| UL-17, UL-18 | nhiều vai trò, `roles: []` | `UserListApiIntegrationTest:280 multipleRolesAndNoRoles` | pass |
| UL-19 | `lastLoginAt: null` | `UserListApiIntegrationTest:296 neverLoggedInHasNullLastLogin` | pass |
| UC-6 / UL-02 | thiếu token | `UserListApiIntegrationTest:309 missingTokenIs401`, `UserListSecurityTest missingTokenIs401` | pass |
| UL-03 | token rác/sai chữ ký | `UserListApiIntegrationTest:317 garbageTokenIs401` | pass |
| UL-04 | hết hạn, sai loại | `UserListApiIntegrationTest:326 expiredAndWrongTypeTokens` | pass |
| UC-5 / UL-05 | 403 không lộ dữ liệu, 403 trước 400 | `UserListApiIntegrationTest:338 tokenWithoutUserReadIs403AndLeaksNothing`, `UserListSecurityTest tokenWithoutUserReadIs403Envelope`, `forbiddenComesBeforeValidation` | pass |
| UL-25 | thiếu `X-Client-Message-Id` | `UserListApiIntegrationTest:355 missingClientMessageIdIs400BeforeAuth` | pass |
| — | method khác/đường dẫn con vẫn bị từ chối | `UserListApiIntegrationTest:367 otherMethodsAndSubPathsAreDenied` | pass |
| UL-07 | `page` sai (-1, abc, 1.5, quá lớn, 1e2, 0x1) | `UserListApiIntegrationTest:381 invalidPageIs400`, `StrictIntegerEditorTest` | pass |
| UL-08 | `size` sai (0, 101, -1, abc, ...) và biên 1/100 | `UserListApiIntegrationTest:392 invalidSizeIs400`, `:401 sizeBoundariesAreAccepted`, `UserListQueryTest` | pass |
| UL-13 | `status` sai | `UserListApiIntegrationTest:413 invalidStatusIs400` | pass |
| — | status/role rỗng = không lọc (giả định) | `UserListApiIntegrationTest:423 blankStatusAndRoleMeanNoFilter` | pass |
| UL-15 | `role` sai | `UserListApiIntegrationTest:434 invalidRoleIs400` | pass |
| UL-09..11 | keyword username/email/hoa-thường | `UserListApiIntegrationTest:445 keywordMatchesUsernameAndEmailCaseInsensitive`, `UserListRepositoryTest keywordMatchesUsernameOrEmailCaseInsensitively` | pass |
| UL-12, UL-34 | lọc status theo cột (LOCKED hết hạn vẫn hiện) | `UserListApiIntegrationTest:458 statusFilterUsesColumn`, `UserListRepositoryTest statusFiltersOnColumnEvenWhenLockExpired` | pass |
| UL-14 | lọc role, trả đủ vai trò | `UserListApiIntegrationTest:472 roleFilterReturnsFullRolesOfMatchedUsers` | pass |
| UL-16 | xóa mềm không xuất hiện | `UserListApiIntegrationTest:487 softDeletedUsersAreExcluded`, `UserListRepositoryTest softDeletedUsersNeverAppear` | pass |
| UL-20 | không kết quả | `UserListApiIntegrationTest:501 noMatchHasZeroTotals` | pass |
| UL-21 | trang vượt cuối (kể cả `page=2147483647`) | `UserListApiIntegrationTest:518 pageBeyondLastIsEmpty200`, `UserListReaderTest hugeOffsetOnlyCounts` | pass |
| UL-22 | cùng `createdAt` → `id DESC`, ổn định giữa trang | `UserListApiIntegrationTest:538 sameCreatedAtOrderedByIdDescStableAcrossPages`, `UserListRepositoryTest sameCreatedAtOrdersByIdDescendingAcrossPages` | pass |
| UL-26 | `%`, `_`, `\` là ký tự thường | `UserListApiIntegrationTest:556 likeCharactersAreLiteral`, `UserListRepositoryTest likeWildcardsInKeywordAreLiteral` | pass |
| UL-27 | trim keyword | `UserListApiIntegrationTest:570 keywordIsTrimmed`, `UserListQueryTest keywordIsStrippedAndBlankBecomesNull` | pass |
| UL-28 | vai trò xóa mềm / liên kết thu hồi | `UserListApiIntegrationTest:584 deletedRoleOrRevokedAssignmentIsIgnored`, `UserListRepositoryTest roleFilterUsesOnlyEffectiveAssignments`, `effectiveRoleCodesForManyUsersInOneQuery` | pass |
| UL-29 | AND các bộ lọc, tổng/trang đúng | `UserListApiIntegrationTest:610 combinedFiltersAreAnded` | pass |
| UL-30 | 45 user, 3 trang | `UserListApiIntegrationTest:633 fortyFiveUsersAcrossThreePages`, `PaginationTest` | pass |
| UL-31 | `sort`/`orderBy` bị bỏ qua | `UserListApiIntegrationTest:659 clientSortParametersAreIgnored`, `UserListReaderTest alwaysUsesFixedOrderAndRequestedPage` | pass |
| — | ký tự phá SQL trong keyword vô hại (NUL → 400) | `UserListApiIntegrationTest:675 sqlMetaCharactersInKeywordAreHarmless`, `UserListQueryTest keywordWithNulIsInvalid` | pass |
| UC-7 / UL-32 | 503 / 500 không lộ chi tiết | `UserListApiIntegrationTest:689 databaseFailuresAre503Or500WithoutDetails`, `UserListServiceTest transientInfrastructureFailureBecomes503` | pass |
| UL-35 | `keyword` biên 100 (200) / 101 (400), kể cả sau trim | `UserListApiIntegrationTest keywordLengthCapIs100`, `UserListQueryTest keywordLengthCapIs100AfterTrim` | pass |
| UL-33 | log không có token/email/keyword; có `userId` | `UserListApiIntegrationTest:711 logsNeverContainTokensEmailsOrKeyword` | pass |
| — | `userId` MDC được dọn (kể cả lượt 400) | `UserListMdcCleanupIntegrationTest userIdIsClearedAfterEveryListRequest` | pass |
| — | `perms` → authority; `verifyClaims`; `perms` sai kiểu | `BearerAuthenticationFilterTest permissionsBecomeAuthorities`, `AccessTokenVerifierTest verifyClaims*`, `malformedPermsClaimIsInvalid` | pass |
| — | kiến trúc: module boundary, controller extends `BaseController` | `ModuleBoundaryTest`, `ControllerRulesTest` | pass |

## Compatibility & migration
Không đổi endpoint cũ. Thay đổi nội bộ có chủ đích: `BearerAuthenticationFilter` giờ đặt authority từ claim `perms` (trước đây danh sách rỗng) và matcher của bộ lọc thêm `GET /api/v1/users`; các endpoint Bearer cũ (`logout`, `me`, `change-password`) không đọc authority nên không đổi hành vi. `AccessTokenVerifier.verify(String)` giữ nguyên chữ ký (gọi `verifyClaims`); token có `perms` sai kiểu nay bị `401 INVALID_ACCESS_TOKEN` (token do hệ thống phát luôn là danh sách chuỗi). Rollout: không cần thứ tự đặc biệt, không flag; rollback = gỡ controller và dòng cấu hình (không dữ liệu để hoàn tác).

## Assumptions & open questions
1. `status`/`role`/`keyword` rỗng hoặc chỉ khoảng trắng coi như không lọc (Spring không phân biệt "vắng" và "rỗng" với enum); giá trị có khoảng trắng bao quanh (`ACTIVE%20`) được cắt rồi so khớp. Hợp đồng nói "sai → 400"; nếu Owner muốn rỗng cũng 400 thì đổi sang kiểu `String` + `@Pattern`.
2. `page`/`size` chỉ nhận số thập phân ASCII; `page=` rỗng dùng mặc định.
3. `keyword` có trần 100 ký tự sau khi cắt (Owner chốt 2026-12-28); vượt → `400 VALIDATION_ERROR`, `details` nêu `keyword`. Chuỗi rất dài (ví dụ 100000 ký tự) bị Tomcat từ chối bằng trang HTML trước khi vào ứng dụng: đó là giới hạn của container (dòng yêu cầu), chỉ ghi chú, không sửa. `status`/`role`/`keyword` rỗng hoặc chỉ khoảng trắng = không lọc (Owner giữ nguyên, 200). Lỗi 500 thay vì 503 khi DB dừng giữa truy vấn (QA-03) chấp nhận như 0033.
4. Quyền kiểm bằng claim nên thu hồi `user:read` chỉ có hiệu lực sau tối đa 15 phút (ADR 0024).
5. Chưa có chỉ mục hỗ trợ tìm "chứa" và sắp xếp theo `created_at` (xem mục Data model): quét toàn bảng khi lớn; cần ticket migration riêng.
6. UL-32 (DB tạm dừng) được kiểm bằng cách giả lập lỗi `DataAccessResourceFailureException` ở repository; chưa dừng container thật.

## Verification
Xem mục Outcome trong ticket (số test, `BUILD SUCCESS`, `curl` thật trên Postgres 16).
