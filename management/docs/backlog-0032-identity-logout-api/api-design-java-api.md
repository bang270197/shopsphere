# API design — Identity: đăng xuất mọi thiết bị `POST /api/v1/auth/logout` (java-api)

**Ticket:** [backlog/0032-identity-logout-api.md](../../backlog/0032-identity-logout-api.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-25
**Compatibility:** new (endpoint mới). Hành vi của endpoint khác không đổi. Không có migration, không biến môi trường mới. Một thay đổi hành vi nhỏ: `POST /api/v1/auth/logout` trước đây `401 UNAUTHORIZED` (denyAll), nay là endpoint thật.

## Overview
Đăng xuất khỏi mọi thiết bị: thu hồi mọi refresh token còn hiệu lực của user trong `sub`, xóa cookie, ghi `LOGOUT`. Phục vụ UC-1..UC-3. Hợp đồng chốt ở [ADR 0020](../../decisions/0020-logout-api-contract.md). Kèm bộ xác thực Bearer tối thiểu chỉ áp cho endpoint này.

## Endpoints

### `POST /api/v1/auth/logout`
- **Auth:** `Authorization: Bearer <access token>` bắt buộc. Cookie `refresh_token` **không** dùng để xác thực (tùy chọn, bị bỏ qua). Không cần vai trò hay quyền; không đòi tài khoản `ACTIVE`.
- **Header bắt buộc:** `X-Client-Message-Id: <tiền tố>-<yyyyMMddHHmmssSSS UTC>` (thiếu/sai → `400 CLIENT_MESSAGE_ID_INVALID`, kiểm **trước** 401).
- **Request body:** không có; nếu client gửi thì bị bỏ qua (kể cả JSON sai hay `Content-Type` lạ).
- **Response `200`:**
```json
{ "success": true,
  "data": { "message": "Đăng xuất thành công", "revokedSessions": 3 },
  "timestamp": "2026-12-25T02:11:48.115Z" }
```
  Header: `Set-Cookie: refresh_token=; Path=/api/v1/auth; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; HttpOnly; SameSite=Lax` (+ `; Secure` khi `REFRESH_COOKIE_SECURE=true`, đúng thuộc tính của cookie lúc đăng nhập, không `Domain`), `Cache-Control: no-store`, `X-Request-Id`, `X-Client-Message-Id`. Body không có token.
- **`revokedSessions`:** số `family_id` có ít nhất một token bị thu hồi **trong lần gọi này** (token đã thu hồi hoặc đã hết hạn, `expires_at <= now`, không bị chạm và không được đếm). Có 3 phiên → 3; gọi lại → 0.
- **Lỗi** (dạng bao ADR 0015, thông điệp tiếng Việt, `details` là object rỗng; cấu trúc giống hệt nhau cho mọi 401):

| HTTP | `error.code` | Khi nào |
|---|---|---|
| 400 | `CLIENT_MESSAGE_ID_INVALID` | thiếu/sai/nhiều header tương quan (trước mọi kiểm tra khác) |
| 401 | `MISSING_ACCESS_TOKEN` | không có header `Authorization`, không phải lược đồ `Bearer` (không phân biệt hoa thường), hoặc token rỗng |
| 401 | `INVALID_ACCESS_TOKEN` | sai chữ ký, bị sửa, `alg=none`, rác, sai `iss`, sai `aud`, thiếu `exp`/`sub`, `sub` không phải UUID |
| 401 | `ACCESS_TOKEN_EXPIRED` | chữ ký đúng và **chỉ** lỗi là `exp <= now` (đồng hồ ứng dụng, không nới sai lệch) |
| 401 | `UNSUPPORTED_TOKEN_TYPE` | chuỗi đúng dạng refresh token, hoặc JWT hợp lệ nhưng thiếu `roles`/`perms` (không phải access token) |
| 500 | `INTERNAL_SERVER_ERROR` | lỗi bất ngờ khi thu hồi/ghi sự kiện; transaction rollback, không cookie xóa, không lộ chi tiết |
| 503 | `SERVICE_UNAVAILABLE` | DB tạm thời không dùng được (mở transaction, mất kết nối, timeout); rollback |

  `429 TOO_MANY_REQUESTS` khai báo sẵn, **chưa dùng**. Các phương thức khác tới `/auth/logout` (GET/PUT/PATCH/DELETE) không phải 200 (`denyAll` → 401 khi chưa xác thực), không đổi dữ liệu.
- **Quy tắc phân loại token** (`AccessTokenVerifier`, thứ tự cố định): (1) khớp `[A-Za-z0-9_-]{43}` (đúng dạng refresh token: 32 byte base64url) → `UNSUPPORTED_TOKEN_TYPE`; (2) giải mã + kiểm chữ ký HS256 thất bại (kể cả rác, `alg=none`) → `INVALID_ACCESS_TOKEN`; chữ ký được kiểm **trước** hạn nên token giả không lộ "hết hạn"; (3) chữ ký đúng: lỗi duy nhất là hết hạn → `ACCESS_TOKEN_EXPIRED`, mọi lỗi `iss`/`aud`/`exp`/`nbf`/`sub` → `INVALID_ACCESS_TOKEN`; (4) hợp lệ nhưng thiếu claim `roles` hoặc `perms` → `UNSUPPORTED_TOKEN_TYPE`.
- **Side effects:** một transaction: `UPDATE identity.refresh_tokens SET revoked_at = :now WHERE user_id = :u AND revoked_at IS NULL AND expires_at > :now RETURNING family_id` rồi `INSERT user_security_events` (`LOGOUT`, `SUCCESS`, `user_id` = `actor_user_id` = `sub`, `ip_address`, `user_agent`, `description`, `metadata {scope: ALL_DEVICES, revokedSessions, reason: LOGOUT_ALL, clientMessageId}`). Luôn ghi sự kiện, kể cả khi `revokedSessions = 0`. Idempotent. `userId` được đặt vào MDC cho log của lượt này và dọn trong `finally`.
- **Đồng thời:** hai logout cùng user: ở READ COMMITTED câu `UPDATE` thứ hai chờ khóa dòng của câu thứ nhất, sau commit không còn dòng thỏa `revoked_at IS NULL` nên trả 0 dòng; tổng `revokedSessions` bằng đúng số family, mỗi lần gọi ghi một sự kiện. Không đếm trước rồi cập nhật (sẽ đếm trùng).
- **CORS:** `allowCredentials=true`, origin trong `CORS_ALLOWED_ORIGINS` (không `*`), cho phép header `Authorization`, `Content-Type`, `X-Client-Message-Id`; preflight `OPTIONS` không cần mã tương quan.

## Sequence diagram
```mermaid
sequenceDiagram
  actor U as Client
  participant CF as CorrelationFilter
  participant BF as BearerAuthenticationFilter
  participant V as AccessTokenVerifier
  participant C as AuthController
  participant S as AuthLogoutService
  participant W as LogoutWriter (tx)
  participant D as Postgres
  U->>CF: POST /api/v1/auth/logout (Bearer, X-Client-Message-Id)
  alt mã tương quan sai
    CF-->>U: 400 CLIENT_MESSAGE_ID_INVALID
  end
  CF->>BF: hợp lệ
  BF->>V: verify(token)
  alt thiếu / sai / hết hạn / sai loại
    V-->>BF: AccessTokenException(code)
    BF-->>U: 401 dạng bao (entry point)
  else hợp lệ
    V-->>BF: userId (sub)
    BF->>C: SecurityContext(userId), authenticated()
    C->>C: MDC userId
    C->>S: logout(userId, client)
    S->>W: revokeAll(userId, client)
    W->>D: BEGIN
    W->>D: UPDATE refresh_tokens ... RETURNING family_id
    W->>D: INSERT user_security_events (LOGOUT)
    W->>D: COMMIT
    W-->>S: revokedSessions
    S-->>C: LogoutResponse
    C-->>U: 200 + Set-Cookie xóa + Cache-Control no-store
  end
  Note over S,D: lỗi trong transaction: rollback cả hai bước; lỗi hạ tầng tạm thời: 503, lỗi khác: 500
```

## Data model
Không migration (V1–V4 nguyên vẹn, `git diff` rỗng). Dùng `identity.refresh_tokens` (V3: `revoked_at`, `expires_at`, `family_id`, `user_id`; chỉ mục `ix_refresh_tokens_user_id` phục vụ câu `UPDATE`) và `identity.user_security_events` (`LOGOUT` đã có trong `SecurityEventType`; `user_id`/`actor_user_id` không có FK nên token của user không tồn tại vẫn ghi được). Thêm truy vấn `RefreshTokenRepository.revokeActiveReturningFamilies(userId, now)` (native `UPDATE ... RETURNING family_id`). Entity mới: không.

## Error model
Dùng chung dạng bao ADR 0015. `ErrorCode` mới (đều 401, đặt sau `INVALID_CREDENTIALS` để lỗi 401 của framework vẫn ra `UNAUTHORIZED`): `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE`. Entry point ghi bao JSON cho mọi 401: mã cụ thể khi là `AccessTokenException`, ngược lại `UNAUTHORIZED` (các endpoint khác không đổi). Log chỉ ghi mã lý do (`BearerAuthenticationFilter`: `Từ chối access token: lý do=<MÃ>`), không token, không header.

## Cấu trúc code
- `common/security`: `AccessTokenVerifier` (Nimbus `NimbusJwtDecoder` HS256 dùng chung `app.jwt.*` và `Clock` với `JwtTokenService`; validator tự viết, không nới sai lệch đồng hồ), `AccessTokenException`, `BearerAuthenticationFilter` (không phải bean; `SecurityConfig` dựng và chỉ áp cho `POST /api/v1/auth/logout`), `SecurityConfig` (`.requestMatchers(POST, "/api/v1/auth/logout").authenticated()`, entry point theo mã).
- `identity`: `AuthController.logout` (`@AuthenticationPrincipal UUID`), `AuthLogoutService` (không transactional, đổi lỗi hạ tầng tạm thời sang 503), `LogoutWriter` (`@Transactional`), `LogoutResponse`.
- Lệch nhỏ so với ticket: ticket ghi `AuthLogoutService` có `@Transactional`; thực tế tách `LogoutWriter` (như `AuthLoginService`/`LoginWriter`, 0031) để lỗi lúc mở/commit transaction cũng được đổi thành 503.

## Third-party integrations
N/A.

## Traceability — use case → test case → test
| Use case | Test case | Test |
|---|---|---|
| UC-1 | TC-01, 02, 05, 18, 19, 22 | `LogoutApiIntegrationTest` (`logoutRevokesAllThreeSessionsClearsCookieAndRecordsEvent`, `singleSessionRevokedSessionsIsOne`, `refreshCookieIsOptionalAndNeverUsedForIdentity`, `requestBodyIsIgnored`); `LogoutCookieSecureIntegrationTest`; `LogoutWriterTest` (`eventCarriesIdentityScopeCountAndClientInfo`); `AuthLogoutServiceTest` |
| UC-1 (401) | TC-06..10, 25 | `missingOrNonBearerAuthorizationIs401Missing`, `expiredTokenIs401Expired`, `tamperedAndGarbageTokensAre401Invalid`, `wrongIssuerAudienceOrBrokenClaimsAre401Invalid`, `refreshTokenInBearerIs401UnsupportedType` (`assertUnauthorized` kiểm cấu trúc chung); `AccessTokenVerifierTest` (12 ca); `BearerAuthenticationFilterTest` (4); `LogoutErrorCodeTest` (3) |
| UC-1 (giao dịch) | TC-14, 15 | `revokeFailureRollsBackAndReturns500Or503`, `eventInsertFailureRollsBackRevocation` |
| UC-1 (sau logout) | TC-16 (phía DB) | `oldRefreshTokensAreRevokedInDatabaseAfterLogout`; `RefreshTokenRepositoryTest` (3 ca mới) |
| UC-2 | TC-03, 04, 17 | `noActiveSessionsIsStill200WithZeroAndEvent`, `repeatedLogoutIsIdempotent`, `concurrentLogoutsRevokeEachFamilyExactlyOnce` (8 vòng); `LogoutWriterTest.zeroSessionsStillRecordsEvent` |
| UC-3 | TC-11, 12, 13 | `disabledAndLockedUsersCanLogout`, `softDeletedUserCanLogout`, `userWithoutRolesCanLogout`, `validTokenForUnknownUserIs200WithZero` |
| An toàn chung | TC-20, 21, 23, 24 | `logsNeverContainTokensOrCookies`, `LogoutMdcCleanupIntegrationTest`, `missingOrBadClientMessageIdIs400BeforeAuth`, `otherMethodsNeverSucceedAndChangeNothing`, `bearerAuthenticationOnlyAppliesToLogout`, `corsPreflightAllowsAuthorizationAndCredentials`; `LoginApiIntegrationTest.onlyPostLoginIsOpen` (cập nhật); `SecurityEnvelopeTest`; ArchUnit (`ControllerRulesTest`, `LoggingRulesTest`, `ModuleBoundaryTest`) |

## Compatibility & migration
- Không đổi cấu hình, biến môi trường hay schema. Frontend: gọi với `Authorization: Bearer`, `credentials: "include"` để trình duyệt xóa cookie; khi nhận 200 xóa trạng thái đăng nhập; khi 401 cũng nên xóa trạng thái; khi 500/503 **không** được coi là đã đăng xuất (server chưa thu hồi).
- Test cũ chỉnh theo hợp đồng mới: `LoginApiIntegrationTest.onlyPostLoginIsOpen` bỏ `POST /auth/logout` khỏi danh sách `UNAUTHORIZED` và kiểm riêng `MISSING_ACCESS_TOKEN`.
- Rollback: gỡ dòng `authenticated()` và bộ lọc Bearer khỏi `SecurityConfig` (endpoint về `denyAll`); không có thay đổi schema.

## Assumptions & open questions
- Một phiên = một `family_id` (ADR 0020 điểm 1). Token đã hết hạn nhưng chưa thu hồi không bị thu hồi (không đếm vào `revokedSessions`).
- Phân loại "không phải access token" dựa vào dạng refresh token (43 ký tự base64url) và việc thiếu `roles`/`perms`, vì chưa có claim loại token riêng. Nếu sau này thêm claim `typ`/`token_use`, đổi ở `AccessTokenVerifier` và cập nhật mục này.
- Lỗi DB làm rollback: lỗi hạ tầng tạm thời → 503 (như đăng nhập); lỗi khác (ví dụ vi phạm ràng buộc khi ghi sự kiện) → 500. TC-14 của design chỉ nói 500; Owner xác nhận cách chia này.
- Token hợp lệ của user không tồn tại: `200` với `0`, vẫn ghi sự kiện (xem use-case, mục Open).
- `Expires=1970...` đi kèm `Max-Age=0` trong `Set-Cookie` là do `ResponseCookie`; vô hại.
- Chưa có rate limiting (gộp ticket chung, ADR 0020 điểm 4); access token đã phát còn dùng được tối đa 15 phút sau logout (ADR 0020, MVP).

## Verification
`sh ./mvnw -B clean verify`: 926 test, 0 lỗi, `BUILD SUCCESS` (chi tiết trong mục Outcome của ticket); chạy ứng dụng profile dev trên Postgres 16 thật, đăng ký, đăng nhập 3 lần, logout → `revokedSessions=3`, gọi lại → 0, `Set-Cookie` xóa đúng, `psql` thấy 3 token `revoked_at` và 2 sự kiện `LOGOUT`; 401 đủ 3 mã khi gọi thiếu/sai/nhầm refresh token; log không chứa token, cookie, mật khẩu.
