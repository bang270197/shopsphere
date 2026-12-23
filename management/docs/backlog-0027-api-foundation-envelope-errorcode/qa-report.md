# QA report — API foundation (ticket 0027)

**Ticket:** [backlog/0027-api-foundation-envelope-errorcode.md](../../backlog/0027-api-foundation-envelope-errorcode.md) · **Use cases:** [use-case.md](use-case.md) · **Test cases:** [test-cases.md](test-cases.md) (BA, 22 TC)
**Verdict:** PASS
**Date:** 2026-12-23 · **Tester:** qa (độc lập, black-box)
**Counts:** 22 passed / 0 failed / 0 blocked (22 TC của BA); QA-NN của tôi: 8 passed / 2 failed (QA-04, QA-05, không đổi verdict, xem mục "Phát hiện cần PM quyết")
**Counts (Phase 2):** 3 passed / 0 failed / 0 blocked (TC-23, TC-24, TC-25); tổng cộng 25 TC: 25 passed / 0 failed / 0 blocked. Verdict gốc ở trên không đổi; xem mục "Phase 2" cuối file.

## Môi trường và cách chạy
- macOS, Java 21 (`JAVA_HOME=/opt/homebrew/Cellar/openjdk@21/21.0.13.1/libexec/openjdk.jdk/Contents/Home`), Maven wrapper `sh ./mvnw`.
- Postgres 16.16 tạm: `docker run --name qa-pg-0027 -p 55437:5432 postgres:16` (DB `shopsphere`, user/pass tạm). Ứng dụng: `sh ./mvnw -B spring-boot:run` trong `backend/`, profile `dev`, `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` trỏ vào container; cổng 8081.
- Khởi động: Flyway "Successfully applied 4 migrations ... now at version v4", Hibernate `validate` qua, `Tomcat started on port 8081`, không ERROR (`qa-evidence/startup-flyway.txt`).
- Dọn dẹp: container `qa-pg-0027` đã xóa, tiến trình ứng dụng đã dừng, cổng 8081 và 55437 trống, không còn container Testcontainers. Mọi lớp thử tạm và mutation chạy trên **bản sao** `backend` trong scratchpad (đã xóa); cây nguồn thật không bị chạm: `git status --short backend` sau cùng trùng khít với lúc bắt đầu, không có file `Qa*`.
- Không chạy lệnh git ghi, không sửa mã sản phẩm. (`git show HEAD:...`, `git diff` chỉ đọc.)

## Kết quả (22 TC của BA)

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | `qa-evidence/tc01-history.txt`, `startup-flyway.txt` | `flyway_schema_history` có 4 dòng v1..v4 `success=t`. Băm nội dung V1, V2, V3 bản làm việc = bản `HEAD` (`4ee4053d1698`, `94ba4fdfc271`, `6b3174d00467`), `git diff HEAD` rỗng. Test `IdentitySchemaTest.committedMigrationsKeepTheirChecksums` ghim 3 checksum, khớp checksum thật trong DB (-2001703358, 1225207720, 1765517362). |
| TC-02 | PASS | `tc02-unique-indexes.txt`, `tc02-users-describe.txt` | `ux_users_username_lower` = `UNIQUE (lower((username)::text))`, `ux_users_email_lower` = `UNIQUE (lower((email)::text))`, không `WHERE`. `ux_roles_code`, `ux_permissions_code`, `ux_user_roles_active`, `ux_role_permissions_active` vẫn `WHERE (deleted_at IS NULL)`. |
| TC-03 | PASS | `tc03-tc04-sql.txt` | Seed `Customer01`/`a@x.com` có `deleted_at`. Chèn `customer01` bị `23505 ... "ux_users_username_lower"`; chèn `A@X.COM` bị `23505 ... "ux_users_email_lower"`; giá trị khác chèn được (đối chứng). |
| TC-04 | PASS | `tc03-tc04-sql.txt` | Username 51 ký tự: `22001 value too long for type character varying(50)`. `information_schema`: `username` varchar 50, `email` varchar 255. |
| TC-05 | PASS | `ErrorCodeTest` (5 test) | Đọc mã: kiểm đủ 10 mã với `HttpStatus` từng mã, `hasSize(10)`, mã chuỗi = tên enum, thông điệp khớp regex chữ Việt có dấu, không còn `VALIDATION_FAILED`/`INTERNAL_ERROR`. Mutation M09 (đổi status `PASSWORD_MISMATCH`) và M18 (thông điệp tiếng Anh) đều ĐỎ. |
| TC-06 | PASS | `ApiEnvelopeTest.successIsWrappedWithoutErrorKey` | Khóa gốc đúng `success,data,timestamp` (`containsExactlyInAnyOrder`), timestamp so bằng chuỗi chính xác. M11 (bỏ `NON_NULL`) ĐỎ. |
| TC-07 | PASS | `ApiEnvelopeTest.apiExceptionBecomesErrorEnvelope`, `apiExceptionDetailsAreReturned` | 409 `USERNAME_ALREADY_EXISTS`; khóa gốc `success,error,timestamp`; `error` đúng `code,message,details`; `details` là object rỗng; có `details` khi truyền. |
| TC-08 | PASS | `ApiEnvelopeTest.validationErrorListsEveryFieldWithoutEchoingValues` | 400 `VALIDATION_ERROR`, `details` có đúng 2 khóa `name`,`password` với thông điệp tiếng Việt; body không chứa `LeakCheck7`; service không được gọi (`invocations()==0`). M07 (phản chiếu giá trị) ĐỎ. |
| TC-09 | PASS | `malformedJsonIsValidationError`, `unknownPropertyIsRejectedAndNothingRuns`; thêm `qa-real-http-embedded-tomcat.txt` | JSON sai: 400 dạng bao, không lộ `nope`/`JsonParseException`. Trường lạ `roles:["ADMIN"]`: 400, không chứa `ADMIN`, handler không chạy. Chạy lại trên Tomcat thật: cùng kết quả. M01 (tắt `fail-on-unknown-properties`) ĐỎ đúng test trường lạ. |
| TC-10 | PASS | `wrongMethodIs405`, `wrongContentTypeIs415`, `unknownPathIs404`; `qa-real-http-embedded-tomcat.txt`; `tc12-tc14-curl.txt` | 405 `METHOD_NOT_ALLOWED`, 415 `UNSUPPORTED_MEDIA_TYPE`, 404 `NOT_FOUND` đều dạng bao (cả MockMvc và Tomcat nhúng). Ứng dụng thật chưa mở endpoint nên chưa đăng nhập thì mọi đường dẫn là 401 (đúng mô tả TC). |
| TC-11 | PASS | `unexpectedExceptionIs500WithoutLeakingAndIsLogged` | 500 `INTERNAL_SERVER_ERROR`, body không có `secret detail`, `IllegalStateException`, `at com.shopsphere`; appender Logback bắt được sự kiện mức `ERROR` có throwable với message `secret detail`. M13 (lộ `cause`) và M14 (bỏ log) đều ĐỎ. |
| TC-12 | PASS | `tc12-tc14-curl.txt` | `curl` thật `GET /api/v1/anything` -> `HTTP/1.1 401`, `Content-Type: application/json;charset=UTF-8`, body `{"success":false,"error":{"code":"UNAUTHORIZED","message":"Bạn cần đăng nhập để thực hiện thao tác này","details":{}},"timestamp":"2026-12-23T03:01:58.293Z"}`. `POST` JSON sai `{bad` tới `/api/v1/anything` cũng 401 (đúng giả định đã nêu). M16 (401 thành 403) ĐỎ 3 test. |
| TC-13 | PASS | `ApiEnvelopeTest.missingAuthorityIs403Envelope`, `SecurityEnvelopeTest.authenticatedButDeniedGets403Envelope` | Cả hai đường: `@PreAuthorize` (qua `GlobalExceptionHandler.handleAccessDenied`) và `denyAll` của `SecurityConfig` thật cho 403 `FORBIDDEN` dạng bao. M12 (bỏ handler) ĐỎ 2 test. |
| TC-14 | PASS | `tc12-tc14-curl.txt`, `ApiEnvelopeTest.onlyVersionedPrefixServesTheEndpoint`, `ApplicationIntegrationTest` | `curl GET /actuator/health` -> `200`, `application/vnd.spring-boot.actuator.v3+json`, `{"status":"UP"}` (không bao). `/api/_test/ok` (tiền tố cũ) -> 404 `NOT_FOUND` khi đường dẫn được mở; `/api/v1/_test/ok` -> 200. Trên ứng dụng thật `/api/anything` là 401 như mọi đường dẫn (denyAll). M02 (đổi `/api/v1` về `/api`) ĐỎ 13/14 test; M17b (health bị chặn) ĐỎ 2 test. |
| TC-15 | PASS | `successIsWrappedWithoutErrorKey`, `qa-extra-cases.txt` | `data.at` = `2026-01-02T03:04:05Z`, `timestamp` = `2026-12-23T03:04:05.678Z`, kiểu chuỗi. M08 (`write-dates-as-timestamps: true`) ĐỎ 2 test. |
| TC-16 | PASS | `PasswordEncoderTest` | Hai hash khác nhau, độ dài 60, regex `^\$2[ab]\$04\$.{53}$` (strength 04 đọc từ profile test), `matches` đúng/sai, không có tiền tố `{`. Test nạp cấu hình thật qua `ConfigDataApplicationContextInitializer` nên `application-test.yml` có tác dụng. M10 (cứng 10) ĐỎ. |
| TC-17 | PASS | `PasswordEncoderTest.handlesUnicodePasswords` | `Mật-khẩu-Mạnh-123` encode/matches đúng, bản bỏ dấu không khớp. Giới hạn 72 byte thuộc lát đăng ký (không kiểm ở đây). |
| TC-18 | PASS | `MapStructSetupTest`, `tc22-clean-verify-summary.txt` | `SampleMapperImpl` là `@Component`, đúng 1 bean, ánh xạ đúng giá trị; `componentModel=spring` đến từ `-Amapstruct.defaultComponentModel=spring` (không ghi trong `@Mapper`). M15 (bỏ tham số) ĐỎ (`UnsatisfiedDependency`). Biên dịch test không cảnh báo thiếu binding Lombok; xem ghi chú F4 về một cảnh báo javac khác ở bước biên dịch main. |
| TC-19 | PASS | `tc19-modulebound-red-green.txt` | Trên bản sao: baseline XANH (3 test). Thêm `identity.mapper.QaTmpMapper` + `catalog.service.QaTmpCaller` gọi nó: `ModuleBoundaryTest` ĐỎ (`modulesOnlyUseOtherModulesThroughTheirApiPackage`, "catalog.. should not depend on identity.controller..,service..,repository..,domain..,dto..,mapper.."). Đối chứng: bỏ `"mapper"` khỏi `INTERNAL_PACKAGES` thì XANH (chứng minh chính mục `mapper` bắt lỗi). Gỡ lớp thử: XANH. |
| TC-20 | PASS | `IdentityEnumTest.securityEventTypeHasTwentyTwoValues`, `registeredWasRenamedToUserRegistered`, `everyEventTypeIsPersistedByName` | 22 giá trị, có `USER_REGISTERED`, không có `REGISTERED`, lưu STRING đủ 22 giá trị. M06b (đổi tên hằng số về `REGISTERED`) ĐỎ 2 test. |
| TC-21 | PASS | `tc21-userharddelete-red-green.txt` | Mã thật XANH. Lớp thử tạm gọi `users.deleteById` / `delete(u)` / `deleteAll()` / `deleteAllById` / `deleteAllInBatch()` trên `UserRepository`: mỗi lần `productionCodeNeverHardDeletesUsers` ĐỎ. Khai báo thêm `void deleteByEmail(String)` trong `UserRepository`: ĐỎ (quy tắc thứ hai). Gỡ hết: XANH. Giới hạn đã biết xác nhận bằng thực nghiệm: gọi qua biến kiểu `JpaRepository<User,UUID>` hoặc `CrudRepository<User,UUID>` KHÔNG bị bắt (T6, T7 xanh). |
| TC-22 | PASS | `tc22-clean-verify-summary.txt`, `tc22-javadoc-check.txt`, `tc22-stale-grep.txt` | `sh ./mvnw -B clean verify`: `Tests run: 153, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS` (23 s); đếm từ log Maven sau `clean`, khớp 119 + 34 trong api-design. Javadoc tiếng Việt: quét 49 khai báo ở `common/api`, `common/error`, `common/security`, `common/config`: chỉ thiếu 2 method cũ có `@Override` của `ProductionSecretsGuard` (không thuộc ticket); riêng constructor private của `ErrorCode` không có Javadoc (nhỏ). Tài liệu dữ liệu khớp migration (chỉ mục không điều kiện, `username(50)`, `USER_REGISTERED`, ghi chú lệch Design v1.0 và trỏ ADR 0015, ngày 2026-12-23). Không còn `VALIDATION_FAILED`, `INTERNAL_ERROR`, `REGISTERED` (trần), `varchar(100)` của `users.username` trong mã/tài liệu backend. |

### Use case
UC-1..UC-10 đều có TC bao phủ và PASS (UC-1: TC-01..04; UC-2: TC-05; UC-3: TC-06..11; UC-4: TC-12, 13; UC-5: TC-14; UC-6: TC-15; UC-7: TC-16, 17; UC-8: TC-18, 19; UC-9: TC-20; UC-10: TC-21). Không phát hiện mâu thuẫn giữa test-cases và use-case.

## Bảng TC ↔ test, đánh giá độ mạnh của test (đã đọc mã từng test)

| TC | Test | Đánh giá |
|---|---|---|
| TC-05 | `ErrorCodeTest` | Mạnh: kiểm đủ 10 mã, status từng mã, tên = mã, tiếng Việt, tên cũ. |
| TC-06/07/08/09/10/11/13/14/15 | `ApiEnvelopeTest` (14 test) | Mạnh. `@WebMvcTest` + `@Import(SecurityConfig, ApiResponseFactory)`; `GlobalExceptionHandler` được nạp bằng quét `@RestControllerAdvice`; Jackson lấy từ `application.yml` thật (mutation M01 và M08 chứng minh cấu hình thật có tác dụng, đây KHÔNG phải cấu hình riêng làm yếu kết quả). Dùng filter chain phụ chỉ-test (`/api/**` permitAll) để request chạm MVC; chain thật được kiểm riêng ở `SecurityEnvelopeTest`. Đồng hồ cố định `@Primary`. |
| TC-12/13 | `SecurityEnvelopeTest`, `ApplicationIntegrationTest` | Mạnh: dùng `SecurityConfig` thật (`denyAll`); `ApplicationIntegrationTest` chạy toàn ứng dụng trên Postgres Testcontainers, assert `success=false`, `error.code`, `details` là map, không có `data`. |
| TC-07/11 (đơn vị) | `GlobalExceptionHandlerTest` | Yếu hơn: `standaloneSetup` + `ObjectMapper` tự dựng (không nạp `application.yml`); chỉ kiểm vài khóa. Không đổi kết luận vì `ApiEnvelopeTest` đã phủ cấu hình thật, nhưng test này không có Javadoc từng method. |
| TC-16/17 | `PasswordEncoderTest` | Mạnh: nạp config profile test; kiểm strength từ cấu hình. |
| TC-18 | `MapStructSetupTest` | Đủ: bean Spring + ánh xạ. Mapper nằm trong `src/test`; chưa có mapper trong `src/main`. |
| TC-19 | `ModuleBoundaryTest` | Đủ sau khi tôi chứng minh đỏ/xanh bằng lớp thử (ticket yêu cầu chứng minh bằng lớp thử tạm, ghi ở báo cáo này). Không có test vi phạm tự động trong repo cho `mapper`. |
| TC-20 | `IdentityEnumTest` | Mạnh (số lượng, tên, lưu DB). |
| TC-21 | `UserHardDeleteRuleTest` | Mạnh cho lời gọi có kiểu tĩnh `UserRepository`; lỗ hổng đã biết với kiểu cha (xác nhận ở trên). Có lớp mẫu vi phạm `UserHardDeleter` trong `src/test` để chứng minh quy tắc đỏ. |
| TC-01..04 | `IdentitySchemaTest`, `IdentityRepositoryTest` | Mạnh: Postgres thật (Testcontainers), kiểm tên chỉ mục trong thông báo lỗi, định nghĩa chỉ mục không `WHERE`, `varchar(50)`, checksum V1-V3. M03/M04/M05 đỏ đúng test. |

## Mutation (trên bản sao) — mỗi lần đúng test liên quan phải đỏ
Chi tiết: `qa-evidence/mutations-summary.txt`, `mutations-failing-tests.txt`.

| # | Phá | Kết quả |
|---|---|---|
| M01 | `fail-on-unknown-properties: false` | ĐỎ `unknownPropertyIsRejectedAndNothingRuns` |
| M02 | `API_PREFIX` `/api/v1` -> `/api` | ĐỎ 13/14 test `ApiEnvelopeTest` (gồm `onlyVersionedPrefixServesTheEndpoint`) |
| M03 | V4: username index thêm `WHERE deleted_at IS NULL` | ĐỎ `rejectsReusingEmailAndUsernameAfterSoftDelete`, `userUniqueIndexesAreUnconditionalAndOthersStayPartial` |
| M04 | V4: email index thêm `WHERE` | ĐỎ cùng 2 test |
| M05 | V4: `username` về `varchar(100)` | ĐỎ `usernameIsVarchar50AndEmailStaysVarchar255` |
| M06b | Đổi `USER_REGISTERED` về `REGISTERED` | ĐỎ `registeredWasRenamedToUserRegistered`, `securityEventTypeHasTwentyTwoValues` (lần M06 đầu vô hiệu do thay nhầm chú thích, đã làm lại) |
| M07 | Handler phản chiếu `getRejectedValue()` vào `details` | ĐỎ `validationErrorListsEveryFieldWithoutEchoingValues` |
| M08 | `write-dates-as-timestamps: true` | ĐỎ `successIsWrappedWithoutErrorKey`, `apiExceptionBecomesErrorEnvelope` |
| M09 | `PASSWORD_MISMATCH` status 409 | ĐỎ `hasTheTenMinimumCodesWithExpectedHttpStatus` |
| M10 | BCrypt strength cứng 10 | ĐỎ `bcryptHashesAreSaltedAndStrengthComesFromConfig` |
| M11 | Bỏ `@JsonInclude(NON_NULL)` | ĐỎ 3 test (thành công, lỗi, 401) |
| M12 | Bỏ handler `AccessDeniedException` | ĐỎ `anonymousOnProtectedMethodIs401Envelope`, `missingAuthorityIs403Envelope` |
| M13 | 500 kèm `ex.getMessage()` | ĐỎ `unexpectedExceptionIs500WithoutLeakingAndIsLogged` |
| M14 | Bỏ `log.error` | ĐỎ cùng test |
| M15 | Bỏ `-Amapstruct.defaultComponentModel=spring` | ĐỎ `MapStructSetupTest` |
| M16 | 401 thành `FORBIDDEN` | ĐỎ `everythingElseIsDeniedWithEnvelope`, `anonymousGets401Envelope`, `malformedJsonToDeniedPathIs401` |
| M17b | Health bị `denyAll` | ĐỎ `healthIsOpenAndUp`, `healthIsNotWrappedInEnvelope` |
| M18 | Thông điệp `VALIDATION_ERROR` tiếng Anh | ĐỎ `codeEqualsNameAndMessageIsVietnamese` |
| M19 | (đối chứng, không đổi gì) | XANH, đúng kỳ vọng |

## Case QA-NN của tôi
| ID | Status | Evidence | Notes |
|---|---|---|---|
| QA-01 | PASS | `qa-extra-cases.txt` | Đồng hồ có nano (`...05.123456789Z`): `timestamp` của bao ra `2026-12-23T03:04:05.123Z` (cắt mili-giây). |
| QA-02 | PASS (ghi chú F2) | `qa-extra-cases.txt` | `Instant` có nano trong `data` ra `2026-12-23T03:04:05.123456789Z`: vẫn ISO UTC có `Z`, nhưng KHÔNG bị cắt mili-giây (chỉ `timestamp` của bao bị cắt). Xem F2. |
| QA-03 | PASS | `qa-extra-cases.txt` | `details` không bao giờ `null`: `ErrorBody(null)`, `ApiException(code, null)`, `failure(code, null)` đều ra `{}`. |
| QA-04 | FAIL (không đổi verdict) | `qa-extra-cases.txt`, `qa-real-http-embedded-tomcat.txt` | 406: `Accept: garbage` -> `406` không `Content-Type`, body rỗng (không phải bao). Xem F1. |
| QA-05 | FAIL (không đổi verdict) | cùng 2 file | `Accept: application/xml`, `text/plain`, `text/html` (không có `*/*`) trên endpoint thành công/`ApiException`/404/500: Tomcat thật trả `401 UNAUTHORIZED` (sai status và sai mã); MockMvc thì ngoại lệ lọt ra khỏi advice. Xem F1. |
| QA-06 | PASS | `qa-extra-cases.txt` | Sai kiểu trường (`name` là object chứa `SecretValue99`, `password` là số), body rỗng, body `null`: đều 400 `VALIDATION_ERROR` dạng bao, không lộ giá trị. |
| QA-07 | PASS (ghi chú) | `qa-extra-cases.txt`, `qa-curl-extra.txt` | Body JSON 5 MB tới endpoint hợp lệ: 200 (không có giới hạn kích thước JSON ở tầng ứng dụng). `curl` 20 MB tới đường dẫn bị chặn: 401 dạng bao. Chỉ để PM biết, chưa có yêu cầu giới hạn. |
| QA-08 | PASS | `tc03-tc04-sql.txt` | Username đúng 50 ký tự chèn được, 51 bị từ chối; email 255 chèn được, 256 bị từ chối (`varchar(255)`); `roles.code` vẫn tái dùng được sau xóa mềm (partial không đổi). |
| QA-09 | PASS | `tc12-tc14-curl.txt` | CORS: preflight `OPTIONS /api/v1/auth/register` từ `http://localhost:3000` -> 200 với `Access-Control-Allow-Origin: http://localhost:3000`, Methods `GET,POST,PUT,PATCH,DELETE,OPTIONS`; `GET` thường kèm `Origin` cũng có header ACAO. Origin lạ `http://evil.example` -> 403 `Invalid CORS request` (xem F5). |
| QA-10 | PASS | `qa-real-http-embedded-tomcat.txt` | `@PreAuthorize` ném `AccessDeniedException` trong controller khi chưa đăng nhập trả 401 dạng bao (không phải 500), đã đăng nhập thiếu quyền trả 403 (MockMvc, `ApiEnvelopeTest`); `HEAD` trả 200. Actuator khác (`/actuator/env`, `/actuator/info`) 401. |

## Phát hiện cần PM quyết (không đổi verdict theo quy tắc, nhưng nên xử lý)

- **F1 (trung bình) — 406 và `Accept` không chấp nhận JSON làm hỏng dạng bao.** Điều kiện: header `Accept` không chứa `application/json` hoặc `*/*` (ví dụ `application/xml`, `text/plain`, `text/html`).
  - Steps: Tomcat nhúng + controller thử `/api/v1/_test/ok` (hoặc `domain-error`, `boom`), `Accept: application/xml`.
  - Expected: use-case.md (Assumption) nói lỗi 406 "quy về `VALIDATION_ERROR` giữ nguyên status", và UC-3 nói body lỗi luôn dạng bao.
  - Actual: `401 {"error":{"code":"UNAUTHORIZED",...}}`, đúng cả với endpoint thành công (200) hay 409/404/500: advice ghi bao theo `Accept` không được, ngoại lệ lọt tới ERROR dispatch, bị `denyAll` chặn thành 401. Với `Accept: garbage`: 406 body rỗng. Hệ quả: client gửi `Accept: text/plain` có thể tưởng mình hết phiên đăng nhập. Chưa có TC nào bao trùm 406 nên không đổi verdict; PM quyết: (a) thêm TC và sửa (ví dụ ép `produces` JSON cho advice hoặc mã 406 riêng), (b) ghi nhận giới hạn và sửa ở ticket 0028.
- **F2 (thấp) — Tài liệu và mã lệch về mili-giây cho `data`.** api-design nói "Instant ra ISO-8601 UTC có Z, cắt về mili-giây", nhưng chỉ `timestamp` của bao bị cắt; `Instant` trong `data` ra đủ nano/micro (ví dụ `createdAt` từ `timestamptz` sẽ có 6 chữ số). TC-15 (ISO UTC có `Z`) vẫn đạt. Cần sửa lời văn hoặc thêm serializer.
- **F3 (thấp) — `backend/README.md:30` còn cũ:** "every `@RestController` is served under `/api`". Ticket đã cập nhật `01-overview.md` và `coding-conventions.md` nhưng không cập nhật README.
- **F4 (thấp) — Cảnh báo javac ở biên dịch main:** `[WARNING] The following options were not recognized by any processor: '[mapstruct.unmappedTargetPolicy, mapstruct.defaultComponentModel]'` vì chưa có `@Mapper` nào trong `src/main` (xem `tc22-clean-verify-summary.txt`). Vô hại; sẽ hết khi có mapper thật. Biên dịch test (có `SampleMapper`) không cảnh báo.
- **F5 (thấp, ngoài phạm vi TC) — phản hồi không phải bao ở tầng container/CORS:** `TRACE /api/v1/anything` -> `400` thân rỗng (Tomcat); preflight từ origin lạ -> `403 "Invalid CORS request"` văn bản thường. Không thuộc UC-3 nhưng trái cam kết "mọi response" nếu PM muốn nghiêm ngặt.
- **F6 (đã biết, xác nhận) — Quy tắc ArchUnit hard-delete bỏ lọt** lời gọi qua kiểu cha (`JpaRepository`/`CrudRepository`) và `@Query` xóa tự viết (T6, T7 xanh). Đúng như "Open" trong use-case.md; cần review code.
- **F7 (ghi chú nền, không thuộc ticket) —** log khởi động có `UserDetailsServiceAutoConfiguration` "Using generated security password" (tài khoản mặc định của Spring Boot; không dùng được vì chưa cấu hình `httpBasic`/`formLogin`, nhưng nên tắt khi làm lát đăng nhập).

## Not verified
- 400 dạng bao trên ứng dụng thật qua `curl` (đúng thiết kế: `denyAll` cho 401 trước khi đọc body); thay bằng Tomcat nhúng + `MockMvc` với controller thử (`qa-real-http-embedded-tomcat.txt`: 400 JSON sai, trường lạ, validation, 405, 415, 404, 500).
- 404 dạng bao khi "đã xác thực" trên chain thật (chain thật `denyAll`, đường dẫn chưa mở: chỉ kiểm bằng chain thử).
- Giới hạn 72 byte mật khẩu, validator username/email/password, đăng ký (ticket 0028).
- Hiệu năng BCrypt strength 10 (chỉ kiểm cấu hình; test dùng 4).
- Frontend (chưa nối backend).
- Thử `%zz` (URL sai mã hóa) bằng client thật: client Java từ chối trước khi gửi; không chạy lại bằng `curl`.

## Evidence (`qa-evidence/`)
`startup-flyway.txt`, `tc01-history.txt`, `tc02-unique-indexes.txt`, `tc02-users-describe.txt`, `tc03-tc04-sql.txt`, `tc12-tc14-curl.txt`, `qa-curl-extra.txt`, `targeted-tests-summary.txt` (79 test, 0 lỗi, lệnh trong brief), `tc19-modulebound-red-green.txt`, `tc21-userharddelete-red-green.txt`, `mutations-summary.txt`, `mutations-failing-tests.txt`, `qa-extra-cases.txt`, `qa-real-http-embedded-tomcat.txt`, `tc22-clean-verify-summary.txt`, `tc22-javadoc-check.txt`, `tc22-stale-grep.txt`. Không có token/cookie/mật khẩu thật (chỉ dữ liệu giả `Customer01`, `a@x.com`, `LeakCheck7`).


---

# Phase 2 — kiểm lại sửa F1, F2, F3 (ngày 2026-12-23)

**Verdict (Phase 2):** PASS
**Counts (Phase 2):** 3 passed / 0 failed / 0 blocked (TC-23, TC-24, TC-25). QA-NN mới: 7 passed / 1 finding mới (F8, Accept của actuator).
**Phạm vi:** test-cases mới TC-23..25 + mục "Phase 2" của ticket. Verdict gốc (22 TC) và các mục phía trên giữ nguyên.

## Môi trường (Phase 2)
- Cùng máy/Java 21 như trên. Postgres 16 tạm: container `qa-pg-0027b`, cổng host 55438. Ứng dụng `sh ./mvnw -B spring-boot:run`, profile `dev`, cổng 8081: Flyway "Successfully applied 4 migrations ... now at version v4", `Started ShopSphereApplication in 2.044 seconds`.
- Mutation chạy trên **bản sao** `backend` trong scratchpad (đã xóa). Cây thật không bị sửa; xác nhận cuối: băm SHA-1 mọi file `backend/` (trừ `target/` và `.idea/`) trước/sau giống hệt; `git status --short` và `git diff` (tracked) trước/sau giống hệt; chỉ `target/` đổi (đầu ra build do `spring-boot:run` và `clean verify`). `.idea/*` do IDE tự ghi, không phải tôi.
- Dọn: container `qa-pg-0027b` đã xóa; ứng dụng đã dừng; cổng 8081 và 55438 trống; không còn container `qa-pg*`. Không chạy lệnh git ghi.

## Kết quả

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-23 | PASS | `qa-evidence/p2-tc23-curl.txt`, `p2-qa-probe-embedded.txt`, `p2-mutations.txt` | Xem 23.1 và 23.2. |
| TC-24 | PASS | `p2-mutations.txt`, `p2-qa-probe-embedded.txt` | Xem mục TC-24. |
| TC-25 | PASS | `p2-tc25-grep.txt` | Xem mục TC-25. |

### TC-23.1 `curl` thật trên ứng dụng chạy thật (Postgres thật)
`GET /api/v1/anything` với `Accept` = `application/xml`, `text/plain`, `text/html`, `*/*`, `application/json`, `garbage` và không có header (`-H 'Accept:'`): **cả 7 đều `HTTP/1.1 401`, `Content-Type: application/json;charset=UTF-8`, thân** `{"success":false,"error":{"code":"UNAUTHORIZED","message":"Bạn cần đăng nhập để thực hiện thao tác này","details":{}},"timestamp":"...Z"}` (không rỗng). `POST` JSON sai `{bad` với `Accept` `application/xml`, `text/plain`, `garbage`: cùng kết quả 401 dạng bao. Trước Phase 2 các giá trị `application/xml`/`text/plain`/`text/html` cũng cho 401 nhưng sai mã nghiệp vụ ở endpoint thành công, và `garbage` cho 406 rỗng (F1); trên ứng dụng thật chưa mở endpoint nên 401 là kết quả đúng của mọi đường dẫn, còn các status khác kiểm ở 23.2.

### TC-23.2 `AcceptHeaderRealHttpTest` (71 test: 70 ca + 1 ca Instant) có thật sự đi qua cấu hình thật không
Đã đọc mã. Kết luận: **có**, kèm giới hạn.
- `@SpringBootTest(RANDOM_PORT)` + `@ActiveProfiles("test")` + Postgres Testcontainers: toàn bộ ứng dụng (cùng `application.yml`, `ContentNegotiationConfig`, `GlobalExceptionHandler`, `SecurityConfig`, `ApiPrefixConfig`, Jackson) trên Tomcat nhúng; client là `java.net.http.HttpClient` thật qua socket. Ma trận 10 tình huống x 7 Accept = 70 ca: 200, 400 (validation), 400 (JSON sai), 401, 403, 404, 405, 409, 415, 500.
- Bằng chứng nó không bị cấu hình riêng làm yếu: phá `ContentNegotiationConfig` làm test đỏ (mục mutation), nghĩa là chính bean cấu hình thật có tác dụng.
- **Giới hạn của phần chỉ có trong test** (`TestWiring`): (a) một `SecurityFilterChain` `@Order(1)` chỉ-test với `securityMatcher("/api/v1/_test/**")`, `csrf` tắt và `permitAll`, nên các ca 200/400/404/405/409/415/500 đi qua chuỗi thử đó, KHÔNG qua `denyAll` thật (trên sản phẩm thật những status này chỉ đến được sau khi có xác thực, chưa có ở ticket này); chuỗi thật chỉ được kiểm bằng 401 và 403. (b) 403 dùng một servlet filter chỉ-test đặt `SecurityContext` vào request attribute khi có header `X-Test-Authenticated`; nó giả lập người dùng đã đăng nhập, nên `AccessDeniedHandler`/`AuthenticationEntryPoint` là thật nhưng bước xác thực (JWT) là giả và chưa tồn tại. (c) `EnvelopeTestController` chỉ có trong `src/test`. (d) Bỏ qua tầng container: `Accept` quá dài (xem QA-12) không được kiểm.
- Tôi chạy thêm một probe (chỉ trong bản sao): 10 tình huống x `Accept` {`application/xml`, không có, 7014 ký tự, `a/b;q=zzz,,,;;`} + `HEAD` + `OPTIONS` (`p2-qa-probe-embedded.txt`): mọi status đúng, `Content-Type` luôn JSON, thân khác rỗng (trừ HEAD/OPTIONS đúng thiết kế).

### TC-24 cắt mili giây (F2)
- Đã đọc `InstantMillisSerializer` (`@JsonComponent`, `DateTimeFormatter.ISO_INSTANT.format(value.truncatedTo(MILLIS))`), `InstantSerializationTest` (`@JsonTest` + `@Import`) và `AcceptHeaderRealHttpTest.instantsAreTruncatedToMillisInDataAndTimestamp`. Quan sát: `123456789` ns -> `...05.123Z` ở cả `data.at` và `timestamp`; `05Z` tròn giây không có phần thập phân; `05.120Z` giữ 3 chữ số; không số epoch, luôn chuỗi có `Z`.
- Điều agent thừa nhận (test chưa từng thấy ĐỎ trước khi sửa): tôi chứng minh nó bắt được lỗi bằng phá thử trên bản sao (chạy 87 test: `AcceptHeaderRealHttpTest` 71 + `InstantSerializationTest` 2 + `ApiEnvelopeTest` 14; baseline 0 lỗi):

| Phá | Test ĐỎ |
|---|---|
| MA: bỏ `.truncatedTo(ChronoUnit.MILLIS)` | `InstantSerializationTest.truncatesNanosToMillisInDataAndTimestamp`, `AcceptHeaderRealHttpTest.instantsAreTruncatedToMillisInDataAndTimestamp` (2) |
| MB: bỏ `@JsonComponent` | cùng 2 test (2) |
| MC: đổi sang `ISO_OFFSET_DATE_TIME` (UTC, vẫn cắt mili) | `InstantSerializationTest.keepsWholeSecondsAndThreeDigitMillis` (1): `120 ms` ra `.12Z` thay vì `.120Z` vì `ISO_OFFSET_DATE_TIME` bỏ số 0 cuối; hai test nano vẫn xanh, nên test "ba chữ số" là test duy nhất bắt MC |

Lưu ý: MC chỉ lộ vì có ca `.120Z`; một test chỉ có ca nano sẽ bỏ lọt. Đánh giá: bộ test TC-24 đủ mạnh cho 3 lỗi này (mỗi lỗi có ít nhất 1 test đỏ).

### F1: phá thử `ContentNegotiationConfig` (cùng 87 test)

| Phá | Kết quả |
|---|---|
| MD: bỏ `ignoreAcceptHeader(true)` (còn `defaultContentType`) | 32 ĐỎ, toàn `acceptHeaderNeverChangesStatusOrEnvelope` (25 sai status, 7 sai `Content-Type`) |
| ME: bỏ `defaultContentType` (còn `ignoreAcceptHeader(true)`) | Ứng dụng KHÔNG khởi động: `IllegalArgumentException: At least one ContentNegotiationStrategy is expected`; 85 test lỗi (context). Mọi test dùng context ĐỎ, tức `defaultContentType` là bắt buộc đi kèm |
| MF: xóa hẳn `ContentNegotiationConfig` | 32 ĐỎ, giống MD |

`ApiEnvelopeTest` (MockMvc) KHÔNG đỏ ở MD/MF (chỉ test Tomcat thật bắt), nên `AcceptHeaderRealHttpTest` là test duy nhất bảo vệ F1: không được xóa/đổi thành MockMvc. Mỗi lần phá đã hoàn nguyên bằng cách chép lại file gốc và `diff` rỗng; toàn bộ phá thử ở bản sao, nên cây thật vốn không bị chạm (xác nhận bằng băm ở trên).

### TC-25 tài liệu (F3)
`backend/README.md` dòng 30-31 nay nói `/api/v1`, bao `ApiResponse` thành công và lỗi, "ignores the request `Accept` header", "ISO-8601 UTC with `Z`, truncated to milliseconds". Quét `/api` không theo sau bởi `/v1` trong `README.md` + `documents/**/*.md`: 4 khớp, đều là tên gói/đường dẫn tài liệu (`common/api`, `../docs/api/`, `api-design-java-api.md`), không phải URL. Trong `src/`: chỉ `SecurityConfig` có `/api/**` (CORS, khớp cả `/api/v1/**`, hợp lệ) và vài test/Javadoc nói về `/api/**` hoặc đường dẫn cũ để chứng minh 404. Liệt kê: `qa-evidence/p2-tc25-grep.txt`. Không còn `/api/` cũ trong hướng dẫn.

### Build đầy đủ và Javadoc
- `sh ./mvnw -B clean verify`: `Tests run: 226, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS` (25 s); đếm từ log sau `clean`, tổng theo từng lớp cũng 226 (`p2-verify-perclass.txt`). Còn cảnh báo javac MapStruct (F4, như cũ).
- Javadoc tiếng Việt: `ContentNegotiationConfig` (2/2 khai báo), `InstantMillisSerializer` (3/3), các test mới `AcceptHeaderRealHttpTest` (9/9), `InstantSerializationTest` (3/3), `EnvelopeTestController` (11/11): đều có Javadoc tiếng Việt (quét tự động có dấu tiếng Việt, `p2-javadoc-check.txt`; heuristic bỏ qua lớp ẩn danh).

## QA-NN của tôi (Phase 2)
| ID | Status | Evidence | Notes |
|---|---|---|---|
| QA-11 | PASS | `p2-tc23-curl.txt` | `Accept-Charset: x-nonexist`, `Accept-Language: xx-ZZ,;q=`, `Accept-Encoding: br, zzz`: 401 dạng bao. `Accept: a/b;q=zzz,,,;;` (sai cú pháp): 401 dạng bao. |
| QA-12 | PASS (ghi nhận, kiểu F5) | `p2-tc23-curl.txt`, `p2-qa-probe-embedded.txt` | `Accept` 7014 ký tự: 401 dạng bao (dưới giới hạn header). `Accept` 20000 ký tự: Tomcat trả `400` `Content-Type: text/html;charset=utf-8` thân HTML (không phải bao), do giới hạn kích thước header của container; cùng loại với F5. |
| QA-13 | PASS (chỉ ghi nhận) | `p2-tc23-curl.txt`, probe | `Content-Type` không thống nhất charset: 401/403 do Spring Security `application/json;charset=UTF-8`; lỗi/thành công từ MVC `application/json` (không charset). Cả hai đều parse đúng UTF-8 (JSON mặc định UTF-8). Chỉ ghi nhận. |
| QA-14 | PASS | `p2-tc23-curl.txt` | `If-None-Match: *`, `If-None-Match: "abc"` + `If-Modified-Since` năm 2099: vẫn 401 dạng bao, không 304/412. |
| QA-15 | PASS | `p2-tc23-curl.txt`, probe | `HEAD` (cả có `Accept: application/xml`) tới đường dẫn bị chặn: 401, `Content-Type: application/json`, không thân. `HEAD /_test/ok` (xml): 200, JSON, không thân. `OPTIONS`: 200. |
| QA-16 | PASS | `p2-tc23-curl.txt` | `?format=xml` và hậu tố `.xml`: không đổi gì (401 dạng bao), không bật negotiation theo tham số/đuôi. |
| QA-17 | PASS | `p2-qa-actuator-accept.txt` | `/actuator/health` với `Accept` `*/*` và `application/json`: 200 `{"status":"UP"}`. `/actuator/info`, `/nothing` với Accept xml: 401 dạng bao. |
| QA-18 | FINDING (F8) | `p2-f8-actuator-regression.txt`, `p2-qa-actuator-accept.txt` | Xem F8 dưới đây. |

## Phát hiện mới
- **F8 (thấp-trung bình) — Phase 2 làm đổi hành vi của `/actuator/health`.** Nguyên nhân: `ignoreAcceptHeader(true)` + `defaultContentType(application/json)` áp cho toàn bộ Spring MVC, kể cả Actuator.
  - Steps: ứng dụng chạy thật; `curl -i -H 'Accept: application/xml' http://localhost:8081/actuator/health` (cũng với `text/plain`, `text/html`, `application/vnd.spring-boot.actuator.v3+json` đứng riêng, `application/vnd.spring-boot.actuator.v2+json`).
  - Expected: health không bao (`TC-14`, ADR 0015 "không bao"); `Accept` kiểu actuator vẫn được phục vụ như Phase 1 (Content-Type `application/vnd.spring-boot.actuator.v3+json`, `tc12-tc14-curl.txt` dòng 30).
  - Actual: `HTTP/1.1 406`, `Content-Type: application/json`, thân LÀ BAO `{"success":false,"error":{"code":"VALIDATION_ERROR",...}}` (health bị bao và dùng mã `VALIDATION_ERROR` cho 406). Ngoài ra `Accept: */*` / `application/json` giờ trả `Content-Type: application/json` thay vì `application/vnd.spring-boot.actuator.v3+json`. Khi gửi kèm `application/json` hoặc `*/*` thì 200 như cũ.
  - Tác động: probe của Docker/k8s dùng `*/*` nên vẫn đạt; client chỉ gửi `Accept` vendor của actuator (ví dụ Spring Boot Admin) sẽ nhận 406 thay vì 200. Không có TC nào bao trùm (TC-14 chỉ kiểm `*/*`), nên không đổi verdict. PM quyết: chấp nhận và ghi tài liệu, hoặc thu hẹp cấu hình content negotiation chỉ cho `/api/**` (ví dụ không áp cho actuator), thêm TC cho health với `Accept` vendor.
- F5 (đã có): thêm ca `Accept` 20000 ký tự trả 400 HTML ở tầng Tomcat (QA-12).

## Not verified (Phase 2)
- 400/404/405/409/415/500 qua `curl` trên ứng dụng thật: chưa có endpoint mở (denyAll); chỉ kiểm bằng chuỗi/controller chỉ-test trên Tomcat nhúng như đã nêu ở 23.2.
- Xác thực thật (JWT) và 403 bằng người dùng thật: chưa tồn tại; 403 dùng filter giả.
- Hành vi trình duyệt/Spring Boot Admin với actuator ngoài các `curl` ở F8.

## Evidence Phase 2 (`qa-evidence/`)
`p2-tc23-curl.txt`, `p2-qa-probe-embedded.txt`, `p2-mutations.txt`, `p2-tc25-grep.txt`, `p2-verify-perclass.txt`, `p2-javadoc-check.txt`, `p2-qa-actuator-accept.txt`, `p2-f8-actuator-regression.txt`. Chỉ văn bản, không token/cookie/mật khẩu thật.
