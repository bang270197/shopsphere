# QA report — API đăng ký `POST /api/v1/auth/register` (ticket 0028)

**Ticket:** [backlog/0028-identity-register-api.md](../../backlog/0028-identity-register-api.md) · **Test cases:** [test-cases.md](test-cases.md) (BA, TC-01..TC-52) · **Use cases:** [use-case.md](use-case.md) · **API design:** [api-design-java-api.md](api-design-java-api.md)
**Verdict:** PASS
**Date:** 2026-12-23 · **Người kiểm:** `qa` (độc lập, black-box)
**Counts (52 TC của BA):** 52 passed / 0 failed / 0 blocked · **QA-NN của riêng QA:** 13 nhóm; 5 ca FAIL mức P2/P3 (QA-04, QA-04b, QA-07, QA-11, QA-13) không đổi verdict, xem mục "Phát hiện"

## Môi trường và cách chạy
- Postgres 16.16 tạm: `docker run -d --name qa-pg-0028 -e POSTGRES_DB=shopsphere -e POSTGRES_USER=qa -e POSTGRES_PASSWORD=qapw -p 55439:5432 postgres:16` (user/mật khẩu tạm, DB trống).
- Ứng dụng: `sh ./mvnw -B -q spring-boot:run` trong `backend/`, profile `dev` (mặc định), `JAVA_HOME` = openjdk 21.0.13.1, `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` trỏ vào container; cổng 8081. Flyway áp V1–V4 (`Successfully applied 4 migrations ... v4`), Hibernate `validate` qua, `Started ShopSphereApplication in 1.9 s`.
- Kiểm bằng **`curl` thật** (script Python trong scratchpad gọi `curl -s -i` từng request, kiểm bao lỗi tự động) và `psql` (qua `docker exec ... psql`). Tổng cộng khoảng 86 tài khoản được tạo trong DB tạm.
- Mỗi lỗi được kiểm bằng máy: đúng tập khóa `{success:false, error:{code,message,details}, timestamp}`, không có `data`, `error.code` đúng.
- Máy macOS. Không dùng git ghi, không sửa mã sản phẩm. Phá thử (mutation) chỉ trên bản sao trong scratchpad.

## Kết quả 52 TC

Cột "Bằng chứng" trỏ vào `qa-evidence/`. "Test" = test tự động hiện có (đã đọc), "mut" = mutation làm test đỏ (xem mục Mutation).

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | `tc01-07-curl.txt` | 201, body `{success,data{id,username,email,fullName,status=ACTIVE,roles=[CUSTOMER],createdAt=...Z},timestamp}` |
| TC-02 | PASS | `tc01-07-curl.txt` | không có `password/confirmPassword/passwordHash/phone/token`; không header `Set-Cookie`/`Authorization` |
| TC-03 | PASS | `tc01-07-curl.txt`, `tc29-31-db.txt` | `users`: ACTIVE, attempts 0, locked_until rỗng, deleted_at rỗng, hash `$2a$` dài 60; `password_changed_at` lệch `created_at` ~50 micro giây; `crypt()` của pgcrypto xác nhận hash khớp `StrongPass123` |
| TC-04 | PASS | `tc01-07-curl.txt`, `tc43-45-curl.txt` | 1 dòng `user_roles` `CUSTOMER`, `assigned_by` rỗng, `assigned_at` có |
| TC-05 | PASS | `tc01-07-curl.txt`, `qa-extra-curl.txt` | `USER_REGISTERED`/`SUCCESS`, actor rỗng, IP `0:0:0:0:0:0:0:1`, UA `curl/8.7.1`, metadata `{"role": "CUSTOMER"}`; UA 7000 ký tự lưu 500; không audit lần thất bại (86 user = 86 sự kiện) |
| TC-06 | PASS | `tc06-17-curl.txt` | không token/cookie; `GET /api/v1/users/me`, `/anything`, `/auth/login` sau đăng ký đều 401 `UNAUTHORIZED` bao |
| TC-07 | PASS | `tc06-17-curl.txt`, `tc07-10-db.txt` | `" Customer07 "`, `" Customer@Example.com "` ... lưu `Customer07` / `Customer@Example.com` / phone `0912345678`; mật khẩu `" Pass1234 "` giữ khoảng trắng |
| TC-08 | PASS | `tc06-17-curl.txt` | 409 `USERNAME_ALREADY_EXISTS` |
| TC-09 | PASS | `tc06-17-curl.txt` | `customer07`, `CUSTOMER07` đều 409 |
| TC-10 | PASS | `tc10-24-curl.txt`, `tc07-10-db.txt` | `UPDATE identity.users SET deleted_at=now()` rồi POST `customer07`/`Customer07` → 409 |
| TC-11 | PASS | `tc06-17-curl.txt` | 3 và 51 ký tự → 400 `details.username` |
| TC-12 | PASS | `tc06-17-curl.txt` | 4 và 50 ký tự → 201 |
| TC-13 | PASS | `tc06-17-curl.txt` | `customer 01`, `cus@01`, `user-name`, `tên_dùng`, `a<TAB>b`, xuống dòng, NBSP → 400 |
| TC-14 | PASS | `tc06-17-curl.txt` | `_user1`, `user1.`, `..user`, `....`, `user1_`, `.user1` → 400 |
| TC-15 | PASS | `tc06-17-curl.txt` | `customer_01`, `customer.01` → 201 |
| TC-16 | PASS | `tc06-17-curl.txt` | `Admin ROOT Support ShopSphere staff system administrator admin SHOPSPHERE " admin "` → 400 `details.username` (thông điệp riêng "được dành riêng"); mut M13/M13b |
| TC-17 | PASS | `tc06-17-curl.txt` | thiếu / null / rỗng / chỉ khoảng trắng → 400 `details.username` |
| TC-18 | PASS | `tc10-24-curl.txt` | 409 `EMAIL_ALREADY_EXISTS` |
| TC-19 | PASS | `tc10-24-curl.txt` | `user@example.com`, `USER@EXAMPLE.COM` khi đã có `User@example.com` → 409 |
| TC-20 | PASS | `tc10-24-curl.txt` | email của user đã xóa mềm (`Customer@Example.com`), POST `CUSTOMER@EXAMPLE.COM` → 409 |
| TC-21 | PASS | `tc10-24-curl.txt` | 6 giá trị của BA + 7 biến thể (`a@b..com`, `a@-b.com`, `.a@x.com`, `a.@x.com`, `a..b@x.com`, `a@x.c om`, `a@b,c.com`) → 400 `details.email`. Lưu ý: `user@x.com\n` cho 201 vì `strip()` cắt xuống dòng cuối đúng thiết kế (không phải lỗi) |
| TC-22 | PASS | `tc10-24-curl.txt` | đúng 255 ký tự (local 59 ký tự, 3 nhãn miền) → 201; 256 → 400 |
| TC-23 | PASS | `tc10-24-curl.txt` | thiếu/rỗng/blank/null → 400 `details.email` |
| TC-24 | PASS | `tc10-24-curl.txt` | `Other@Example.com` và `user@gmail.com` → 201 |
| TC-25 | PASS | `tc25-41-curl.txt` | 7 ký tự → 400 `details.password` |
| TC-26 | PASS | `tc25-41-curl.txt` | 8 ký tự → 201 |
| TC-27 | PASS | `tc25-41-curl.txt`, `tc-extra-case-mismatch-xff.txt` | 400 `PASSWORD_MISMATCH`, không tạo user; cả khác chỉ hoa/thường (`Password1` vs `password1`) cũng mismatch |
| TC-28 | PASS | `tc25-41-curl.txt` | lệch + username sai → `VALIDATION_ERROR` `details.username` |
| TC-29 | PASS | `tc25-41-curl.txt`, `tc29-31-db.txt` | `" Pass1234 "` → 201; `crypt(' Pass1234 ')` khớp, `crypt('Pass1234')` không khớp; confirm lệch khoảng trắng đầu/cuối → `PASSWORD_MISMATCH` |
| TC-30 | PASS | `tc25-41-curl.txt`, `tc29-31-db.txt` | 72 `A` → 201 (hash khớp 72 ký tự, không khớp 71); 73 → 400 `details.password` |
| TC-31 | PASS | `tc25-41-curl.txt`, `tc29-31-db.txt` | 30 ký tự 3 byte (90 B) → 400; 20 ký tự (60 B) và 24 ký tự (72 B) → 201 và hash khớp; 25 ký tự (75 B) → 400; emoji 4 byte: 18 → 201, 19 → 400; 7 emoji (<8 ký tự) → 400 |
| TC-32 | PASS | `tc25-41-curl.txt` | thiếu `password`/`confirmPassword`/cả hai null → 400 đúng trường |
| TC-33 | PASS | `tc33-log-scan.txt`, `tc33-42-error-bodies.txt`, `app-stdout-redacted.log` | log ứng dụng 627 dòng sau ~86 đăng ký + mọi loại lỗi: 0 lần xuất hiện mật khẩu thử, `confirmPassword`, hash `$2a$`, SĐT; `details` lỗi không chứa giá trị đã gửi (kiểm bằng assert). Ghi chú ở mục Phát hiện (log có `username`/email ở dòng lỗi unique và mật khẩu mặc định của Spring) |
| TC-34 | PASS | `tc25-41-curl.txt` | rỗng/blank/thiếu/null → 400 `details.fullName` |
| TC-35 | PASS | `tc25-41-curl.txt` | 150 → 201, 151 → 400; 150 sau khi cắt (có khoảng trắng hai đầu) → 201 |
| TC-36 | PASS | `tc25-41-curl.txt` | 9 số, 11 số, `1912345678`, `09123456a8`, `0912 345 678`, rỗng, thiếu, `+84...`, chữ số Ả Rập, chữ số full-width → 400 `details.phone` |
| TC-37 | PASS | `tc25-41-curl.txt` | cùng phone `0987654321` hai lần → cả hai 201 |
| TC-38 | PASS | `tc25-41-curl.txt` | `roles:["ADMIN"]` (và `ROLES`) → 400, không tạo user; `user_roles` toàn `CUSTOMER` |
| TC-39 | PASS | `tc25-41-curl.txt` | `role`, `status`, `id`, `deletedAt`, `isAdmin`, `passwordHash` → 400 |
| TC-40 | PASS | `tc25-41-curl.txt` | JSON sai, body rỗng, không body, `[]`, `"abc"`, `null` → 400 `VALIDATION_ERROR` bao; `{}` → 400 với 6 khóa trong `details` |
| TC-41 | PASS | `tc25-41-curl.txt`, `tc43-45-curl.txt` | `text/plain` và thiếu Content-Type → 415 `UNSUPPORTED_MEDIA_TYPE` bao. **Đã ghi nhận kỳ vọng BA đã sửa:** `GET`/`PUT`/`DELETE`/`PATCH` tới `/api/v1/auth/register` → **401 `UNAUTHORIZED`** dạng bao (không 405), xác nhận bằng `curl` |
| TC-42 | PASS | mọi file curl | mọi lỗi trong 52 TC đều qua kiểm máy về dạng bao, thông điệp tiếng Việt. Ngoại lệ ngoài phạm vi TC: QA-07 (header 20000 ký tự, HTML của Tomcat) |
| TC-43 | PASS | `tc43-45-curl.txt` | trùng cả username lẫn email → `USERNAME_ALREADY_EXISTS` |
| TC-44 | PASS | `tc43-45-curl.txt` | register không token → 201 (kể cả kèm Basic/Bearer rác); 14 đường dẫn/method khác (`/actuator/info`, `/actuator/env`, `/api/v1/auth/login` POST/GET, `/auth/register` không prefix, `register/`, `register2`, `;x=1`, `//`, `/AUTH/`, `/error`, `/v3/api-docs`, `/swagger-ui.html`) → 401 bao; chỉ `/actuator/health` → 200. Mật khẩu mặc định sinh ra của Spring không dùng được (Basic → 401). Xem test gap M09a |
| TC-45 | PASS | `tc43-45-curl.txt` | sau 23 lần đăng ký: `CUSTOMER|23`, không `ADMIN/STAFF`; không user nào thiếu/thừa role; `assigned_by` không rỗng = 0; (đếm cuối cùng 86/86/86, `final-db-counts.txt`) |
| TC-46 | PASS | `tc46-config.txt`, `app-stdout-redacted.log` | `roles.deleted_at=now()`, `is_assignable=false`, đổi `code` → mỗi lần 500 `INTERNAL_SERVER_ERROR`, thông điệp chung, số dòng `users/user_roles/events` không đổi (23/23/23); log mức ERROR "Cấu hình sai: vai trò CUSTOMER ..." 3 lần; hoàn nguyên → 201 |
| TC-47 | PASS | test + mut | không thể ép lỗi bằng `curl`; `RegisterApiIntegrationTest.roleAssignmentFailureRollsEverythingBack` (spy ném lỗi → 500 và 0 dòng ở 3 bảng) chạy xanh trong `clean verify`; gỡ `@Transactional` (M11) làm test này **đỏ** |
| TC-48 | PASS | test + mut | như trên với `eventFailureRollsEverythingBack`; M11 đỏ |
| TC-49 | PASS | `tc49-51-parallel.txt` | 3 vòng x 10 `curl &` song song cùng username: mỗi vòng đúng 1x201, 9x409 `USERNAME_ALREADY_EXISTS`; mỗi vòng 1 user/1 role/1 sự kiện. Log có 54 dòng vi phạm `ux_users_username_lower` chứng minh lớp bảo vệ chỉ mục được kích hoạt thật và dịch đúng |
| TC-50 | PASS | `tc49-51-parallel.txt` | 3 vòng x 10 song song cùng email khác hoa/thường: mỗi vòng 1x201, 9x409 `EMAIL_ALREADY_EXISTS`, đúng 1 user, không dòng thừa |
| TC-51 | PASS | `tc49-51-parallel.txt` | `xargs -P20`: 20x201, 20 user/20 role/20 sự kiện, không user nào khác 1 role; 0 lần "deadlock" trong log |
| TC-52 | PASS | `tc52-mvn-verify-summary.txt`, `tc52-javadoc-scan.txt` | `sh ./mvnw -B clean verify` BUILD SUCCESS, **Tests run: 409, Failures: 0, Errors: 0, Skipped: 0** (đúng kỳ vọng 409; `RegisterApiIntegrationTest` 79, `RegisterRequestTest` 13, `UsernameValidatorTest` 29, `EmailValidatorTest` 22, `PhoneValidatorTest` 12, `PasswordValidatorTest` 6, `RegistrationWriterTest` 8, `AuthRegistrationServiceTest` 8, `ModuleBoundaryTest` 3 xanh). Javadoc: quét 28 khai báo viết tay trong `identity/{controller,service,dto,mapper}`, thiếu 0, 100% tiếng Việt (hoặc `{@inheritDoc}`); đối chiếu thủ công 17 file. `grep Register.md` trong `backend/` và trong `api-design-java-api.md`, `use-case.md`: 0 kết quả (chỉ ticket và test-cases nhắc tên file tạm theo đúng ngữ cảnh). `api-design-java-api.md` khớp hành vi thật (dạng bao, mã lỗi, thứ tự kiểm, `createdAt` mili-giây Z, `details` rỗng cho trường lạ/JSON sai) ngoại trừ ghi chú cũ ở "Assumptions" (xem Notes) |

## Đối chiếu TC ↔ test tự động (đã đọc từng test)

| TC | Test chính | Nhận xét |
|---|---|---|
| 01, 02, 06 | `RegisterApiIntegrationTest.successReturnsEnvelopeWithoutSecrets` | Chắc: kiểm từng trường, header, `doesNotContain(password, phone, token, $2)`. TC-06 chỉ thử một đường dẫn (`GET /api/v1/anything`) |
| 03, 04, 05 | `successPersistsUserRoleAndEvent`, `longUserAgentIsTruncatedTo500`, `RegistrationWriterTest.*` | Chắc; kiểm `assigned_by` rỗng, actor rỗng, metadata đúng, hash BCrypt khớp |
| 07 | `trimsButKeepsCase`, `RegisterRequestTest.trimsProfileFieldsButNeverPasswords` | Chắc (M01 đỏ) |
| 08, 09, 18, 19, 43 | `duplicatesAreRejectedCaseInsensitively`, `AuthRegistrationServiceTest.{duplicateUsernameIsRejected,duplicateEmailIsRejected,bothDuplicatedReportsUsernameFirst}`, `UserDuplicateCheckRepositoryTest` | Chắc |
| 10, 20 | `softDeletedAccountsStillBlock`, `UserDuplicateCheckRepositoryTest.softDeletedAccountsStillBlockUsernameAndEmail` | **Yếu ở tầng HTTP:** nếu truy vấn kiểm trùng bỏ qua xóa mềm (M04/M04b), test tích hợp vẫn xanh vì chỉ mục unique DB bắt được và dịch sang 409 cùng mã; chỉ test repository làm đỏ. Hành vi đúng nhưng test tích hợp không chứng minh lớp kiểm trước |
| 11–17 | `invalidFieldIsRejected` (tham số), `UsernameValidatorTest`, `boundaryValuesAreAccepted` | Chắc; thiếu biến thể "khóa vắng mặt" ở tích hợp (chỉ `null`) nhưng `{}` được kiểm thủ công ở curl và unit |
| 21–24 | `invalidFieldIsRejected`, `EmailValidatorTest`, `boundaryValuesAreAccepted` | Chắc |
| 25–26, 30–32 | `passwordRulesAreEnforced`, `PasswordValidatorTest`, `RegisterRequestTest` | Chắc (M03, M03b, M18, M31 đỏ). `boundaryValuesAreAccepted` chỉ assert 201, không assert giá trị lưu |
| 27, 28, 29 | `mismatchedPasswordIsReportedAfterStructureIsValid`, `structuralErrorBeatsMismatch`, `AuthRegistrationServiceTest.confirmPasswordIsComparedExactlyWithoutTrimming` | **Thiếu ca khác chỉ ở hoa/thường:** M14 (`equalsIgnoreCase`) sống sót. Bản thật đúng (curl xác nhận) |
| 33 | `logsNeverContainPasswordsOrHashes`, `toStringNeverPrintsPasswords`, `AuthRegistrationServiceTest` (log appender) | Chắc cho thông điệp log (M17, M21 đỏ); không quét stack trace/mã MDC |
| 34–37 | `invalidFieldIsRejected`, `PhoneValidatorTest`, `phoneIsNotUnique` | Chắc (M23, M24, M28 đỏ) |
| 38, 39 | `unknownFieldsAreRejected` (roles, role, status, id, deletedAt) | Chắc (M10 đỏ 6 test). `RegisterRequestTest` dùng ObjectMapper riêng, không phải cấu hình ứng dụng; phần cấu hình thật do tích hợp phủ |
| 40, 41 | `malformedRequestsUseEnvelope` | Chắc cho JSON sai, rỗng, `text/plain`, GET; không phủ PUT/DELETE/PATCH |
| 42 | `assertError` | Chắc |
| 44 | `malformedRequestsUseEnvelope` (GET 401), `ApplicationIntegrationTest.everythingElseIsDeniedWithEnvelope`, `SecurityEnvelopeTest` | **Thiếu ca "POST khác dưới `/api/v1/auth/**` vẫn bị chặn":** M09a (mở `POST /api/v1/auth/**`) sống sót. Bản thật đúng (curl: `POST /auth/login` → 401) |
| 45 | `onlyCustomerRoleIsEverAssigned` | Chắc (M06 đỏ 5 test) |
| 46 | `misconfiguredCustomerRoleIsA500WithoutUser`, `AuthRegistrationServiceTest.{missingCustomerRoleIsAServerError,nonAssignableCustomerRoleIsAServerError}` | Chắc (M22 đỏ) |
| 47, 48 | `roleAssignmentFailureRollsEverythingBack`, `eventFailureRollsEverythingBack` | Chắc (M11 đỏ cả hai); đếm cả 3 bảng |
| 49, 50, 51 | `parallel*` (HTTP thật, 10/10/20 luồng, chốt bằng latch) | Chắc (M05, M05b đỏ) |
| 52 | build + `ModuleBoundaryTest` + `UserHardDeleteRuleTest` | Xanh |

## Mutation (phá thử trên bản sao, không đụng `backend/`)
Chi tiết: `qa-evidence/mutation-results.txt`. 47 biến thể, mỗi biến thể chạy `./mvnw -B test` trên bản sao đầy đủ (409 test).

- **Bị bắt (đỏ đúng test liên quan), 41/47:** bỏ `strip()` (M01); trim mật khẩu (M02); bỏ kiểm 72 byte (M03) và tính 72 ký tự thay vì byte (M03b); kiểm trùng bỏ qua xóa mềm cho username (M04) và email (M04b); kiểm trùng phân biệt hoa/thường (M04c, M04d); bỏ dịch lỗi unique theo tên chỉ mục (M05) và đảo mã (M05b); gán `ADMIN` (M06) và trả `ADMIN` trong response (M30); email trong `metadata` (M07); `phone` và `passwordHash` lộ ra JSON (M08c, M08d); mở `permitAll` mọi method (M09b) và `/api/**` (M09c); `fail-on-unknown-properties=false` (M10); gỡ `@Transactional` (M11); đảo thứ tự username/email (M12); bỏ danh sách giữ chỗ (M13) hoặc so sánh phân biệt hoa/thường (M13b); so mật khẩu sau khi trim (M14b); không cắt UA (M15); không đặt `passwordChangedAt` (M16); `toString` in mật khẩu (M17); tối thiểu 7 ký tự (M18); email miền không dấu chấm (M19); `assigned_by` có giá trị (M20); log mật khẩu và hash (M21); bỏ lọc `is_assignable` (M22); phone 9 chữ số (M23); username tối đa 60 (M24); `actor_user_id` có giá trị (M25); sai loại sự kiện (M26); email lưu chữ thường (M27); `fullName` 151 (M28); lưu mật khẩu thô (M29); bỏ `@NotNull` của `confirmPassword` (M31); bỏ kiểm trước username (M37) và email (M37b).
- **KHÔNG bị bắt (test gap, hành vi thật đã xác nhận đúng bằng curl):**
  1. **M09a** `permitAll` cho `POST /api/v1/auth/**` (rộng hơn đúng `register`): không test nào đỏ. Cần thêm test "POST `/api/v1/auth/login` (hoặc đường dẫn khác dưới `/auth`) vẫn 401".
  2. **M14** so khớp mật khẩu `equalsIgnoreCase`: không test nào đỏ. Cần thêm ca `Password1` vs `password1` → `PASSWORD_MISMATCH`.
  3. **M35** tin `X-Forwarded-For` cho IP nhật ký bảo mật: không test nào đỏ. Bản thật dùng `getRemoteAddr()` (curl với `X-Forwarded-For: 6.6.6.6` lưu `0:0:0:0:0:0:0:1`).
  4. **M38** (băm trong đối số): biến thể tương đương (hành vi không đổi), không phải lỗ hổng test.
- **Bị bắt chỉ ở một tầng:** M04/M04b chỉ do `UserDuplicateCheckRepositoryTest` bắt (xem nhận xét TC-10).
- **Không biên dịch được:** M08/M08b (thêm trường vào `RegisterResponse` làm test dựng `RegisterResponse` hỏng biên dịch, nên test gắn chặt hình dạng record). Thay bằng M08c/M08d (đã bị bắt).

## QA-NN (ca bổ sung của QA, báo riêng, không đổi verdict)

Evidence: `qa-extra-curl.txt`, `tc-extra-case-mismatch-xff.txt`.

| ID | Status | Nội dung và kết quả |
|---|---|---|
| QA-01 | PASS | Email Unicode/IDN: `tên@...`, `user@münchen.de`, emoji, `＠` full-width, miền kết thúc dấu chấm, `"a b"@...`, `[127.0.0.1]` → 400. Punycode `xn--`, `user+tag@`, TLD số → 201 (đúng thiết kế: ASCII, chặt hơn RFC) |
| QA-02 | PASS | Homoglyph: `аdmin`, `custоmer99` (Cyrillic), `ａｄｍｉｎ` full-width, `ADMİN`, `ſtaff`, ký tự độ rộng 0 → 400 `details.username`. NBSP hai đầu không bị `strip()` cắt (Java `strip()` không cắt NBSP) nên bị từ chối 400: nhất quán, ghi nhận |
| QA-03 | PASS (theo hợp đồng) | Mật khẩu có NUL, `\x01`, xuống dòng, tab, DEL, 8 dấu cách → 201 (hợp đồng không cấm ký tự điều khiển, không yêu cầu độ phức tạp); 7 dấu cách → 400. Chưa thể xác nhận đăng nhập sau này với NUL (chưa có login) |
| QA-04 | FAIL (P2, QA) | `fullName` chứa NUL (`A\u0000B`) → **500 `INTERNAL_SERVER_ERROR`** (Postgres `22021 invalid byte sequence 0x00`, `DataIntegrityViolationException` không phải chỉ mục nên rơi vào 500, log stack trace); đúng ra nên 400 `VALIDATION_ERROR`. Xuống dòng, tab, `\x07`, RTL override, chỉ ký tự độ rộng 0, HTML, SQL được nhận và lưu nguyên (không làm sạch; response là JSON nên không XSS tầng API) |
| QA-04b | FAIL (P2, QA) | `fullName` 76 emoji (76 ký tự nhưng 152 đơn vị UTF-16) → 400 "tối đa 150 ký tự", trong khi hợp đồng nói "1–150 ký tự" và `password` đếm theo code point. `@Size` đếm đơn vị UTF-16; 75 emoji → 201. Ranh giới sai với ký tự ngoài BMP (hiếm) |
| QA-05 | PASS với ghi chú | Body 5 MB và 20 MB, lồng sâu 20000 mảng / 3000 object: luôn 400 bao, không treo, không OOM. Không có giới hạn kích thước body ở tầng ứng dụng (5 MB `fullName` được đọc hết rồi mới báo `fullName` quá dài) |
| QA-06 | PASS | `charset=ISO-8859-1` được tôn trọng đúng (bytes latin-1 → `Á`; bytes UTF-8 gắn nhãn latin-1 bị giải mã sai thành mojibake và lưu, đúng theo nhãn client khai); UTF-16 hoạt động; `\u` escape OK; bytes UTF-8 không hợp lệ → 400; `charset=bogus` → 415 bao; `application/vnd.api+json` → 201 (Jackson `+json`); `Accept: text/html`/`xml` vẫn trả JSON |
| QA-07 | FAIL (P3, QA) | `User-Agent` 7000 ký tự → 201 (lưu 500); 600 ký tự đa byte → 201 (lưu 500); rỗng → lưu null. **20000 ký tự → 400 HTML của Tomcat**, ngoài dạng bao (lỗi cấp connector trước Spring; ngoài phạm vi TC-42 "các lỗi ở trên") |
| QA-08 | PASS | `username` bằng email → 400 `details.username` (có `@`) |
| QA-09 | PASS | Hai đăng ký tuần tự nhanh: email khác hoa/thường → 409 `EMAIL_ALREADY_EXISTS`; username khác hoa/thường → 409 |
| QA-10 | PASS | `createdAt` và `timestamp` khớp `\d{4}-..T..:..:..(\.\d+)?Z`; DB `created_at` UTC `+00` dù JVM chạy `+07:00` (log) |
| QA-11 | FAIL (P3, QA) | Ép kiểu lỏng: số JSON cho `password` (`12345678`) → 201 (băm `"12345678"`); số cho `username` → 201 (`"12345678"`); boolean cho `fullName` → 201 (`"true"`). Số cho `phone` (`912345678`) → 400 (mất số 0), số cho `email` → 400, mảng/object → 400. Nên `MapperFeature.ALLOW_COERCION_OF_SCALARS=false` nếu muốn chặt |
| QA-12 | PASS | Mọi trường `null` → 400 với đủ 6 khóa; mọi trường rỗng → 400 với 5 khóa (`confirmPassword` rỗng không báo vì chỉ `@NotNull`, và `password` rỗng bị bắt) |
| QA-13 | FAIL (P3, QA) | Khóa JSON trùng (`username` hai lần) → 201, giá trị cuối thắng; dữ liệu thừa sau JSON (`{...} trailing`) → 201; khóa viết hoa (`Username`) → 400; comment `/* */` → 400. Nên bật `FAIL_ON_TRAILING_TOKENS` và `STRICT_DUPLICATE_DETECTION` cho "JSON chặt" |

## Phát hiện (đề nghị PM mở ticket/bug, không chặn giao)
1. **QA-04 (nên sửa, P2):** `fullName` có NUL → 500. Thêm kiểm ký tự điều khiển/NUL cho `fullName` (và có thể username/email/phone đã chặn bằng regex) để trả 400. Một request công khai gây 500 + stack trace trong log.
2. **QA-04b (P3):** `fullName` đếm đơn vị UTF-16 chứ không phải ký tự; thống nhất cách đếm.
3. **QA-11/QA-13 (P3):** Jackson chưa thực sự "chặt": ép kiểu scalar, khóa trùng, dữ liệu thừa sau JSON.
4. **QA-07 (P3):** header quá lớn trả HTML ngoài dạng bao (cấu hình Tomcat/`ErrorPage`).
5. **Test gap (nên bổ sung test, hành vi hiện đúng):** M09a (mở rộng `permitAll`), M14 (so khớp mật khẩu phân biệt hoa/thường), M35 (`X-Forwarded-For`), và tích hợp cho xóa mềm (M04/M04b).
6. **Vệ sinh log (thông tin):** (a) Spring Boot in `Using generated security password: ...` ở mỗi lần chạy profile dev vì `UserDetailsServiceAutoConfiguration` vẫn tạo `inMemoryUserDetailsManager` (không dùng được: Basic → 401); nên loại bỏ để log không chứa mật khẩu và để tránh nhầm lẫn khi có JWT. (b) Khi hai request tranh nhau, Hibernate ghi `ERROR ... duplicate key ... Detail: Key (lower(username::text))=(racer1) already exists` kèm stack (54 dòng cho 27 lần trùng): lộ username (và email ở nhánh email) vào log và làm ồn log ở mức ERROR dù đã dịch sang 409. Không có mật khẩu/hash/SĐT.
7. **Phạm vi ngoài ticket (ADR 0015 điểm 19):** không giới hạn tần suất, không giới hạn kích thước body, và thông điệp 409 cho phép dò tài khoản tồn tại.

## Not verified
- TC-47/TC-48 không chạy được bằng `curl` (cần ép lỗi trong tiến trình); xác nhận bằng test tích hợp xanh và mutation M11 đỏ.
- Đăng nhập bằng mật khẩu chứa NUL/Unicode (chưa có API đăng nhập); chỉ xác nhận hash bằng `crypt()` của pgcrypto cho ASCII, 72 ký tự và Unicode.
- Hành vi sau reverse proxy (IP thật), HTTPS, CORS thực tế từ trình duyệt (ngoài phạm vi ticket).
- Hiệu năng và tải ngoài 20 đăng ký song song.
- Profile `prod` (không chạy).

## Notes cho PM
- **TC-41:** BA đã sửa kỳ vọng thành 401; xác nhận thực tế đúng 401 cho GET/PUT/DELETE/PATCH. `api-design-java-api.md` mục "Assumptions" vẫn viết "test case của BA cần chỉnh nếu muốn 405" (câu cũ, nên bỏ cho khớp).
- Không có mâu thuẫn nào giữa test-cases và use-case cần chọn nghĩa.
- Cây nguồn `backend/` không đổi do QA: băm nội dung (loại `target/` và `.idea/`) trước và sau đều `0b3128acb6970cda637142323313ab9f0f741a32` (147 file); `clean verify` chỉ tạo lại `target/`. Container `qa-pg-0028` đã xóa, cổng 8081 và 55439 trống, không còn tiến trình Java, không còn container Testcontainers (`qa-evidence/cleanup.txt`).
- Vì ngăn xếp có Testcontainers, `clean verify` cần Docker chạy.

## Evidence (thư mục `qa-evidence/`)
`tc01-07-curl.txt`, `tc06-17-curl.txt`, `tc07-10-db.txt`, `tc10-24-curl.txt`, `tc25-41-curl.txt`, `tc29-31-db.txt`, `tc33-42-error-bodies.txt`, `tc33-log-scan.txt`, `app-stdout-redacted.log` (mật khẩu mặc định đã che), `tc43-45-curl.txt`, `tc46-config.txt`, `tc49-51-parallel.txt`, `tc-extra-case-mismatch-xff.txt`, `qa-extra-curl.txt`, `tc52-mvn-verify-summary.txt`, `tc52-javadoc-scan.txt`, `mutation-results.txt`, `final-db-counts.txt`, `cleanup.txt`. Không có `Authorization`/token/cookie nào trong evidence; mật khẩu trong evidence là mật khẩu thử.

---

# Phase 2 — kiểm lại các phát hiện của qa (2026-12-23)

**Ticket:** [0028](../../backlog/0028-identity-register-api.md) · **Verdict (Phase 2): PASS** · **Ngày:** 2026-12-23
**Phần Phase 1 ở trên (Verdict 52/52) giữ nguyên, không sửa.**
**Môi trường:** macOS, JDK 21; Postgres 16 tạm trong Docker (`qa-pg-0028b`, cổng 55440); `sh ./mvnw spring-boot:run` profile `dev` trỏ vào container, cổng 8081; `curl` thật vào `POST /api/v1/auth/register`; psql qua `docker exec`. Agent triển khai bị ngắt trước khi chạy `curl`, nên đây là lần kiểm hành vi thật đầu tiên của Phase 2. Mọi phá thử (mutation) chạy trên bản sao trong scratchpad; cây `backend/` không bị sửa.

## Kết quả TC-53..TC-60

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-53 | PASS | `qa-evidence/p2-tc53.txt` | `fullName` chứa NUL, `\n`, `\t`, `\r`, DEL (`\u007f`), C1 (`\u0085`, `\u009f`), ESC → cả 8 ca `400 VALIDATION_ERROR`, `details.fullName`; không 500; 0 stack trace trong log; `users/user_roles/user_security_events` vẫn 0 sau 8 request lỗi |
| TC-54 | PASS | `p2-tc54.txt`, `p2-tc54b.txt` | 150 emoji → 201 (DB `char_length`=150); 151 emoji → 400; 76 emoji → 201 (lỗi cũ QA-04b đã hết); 150 chữ `a` → 201, 151 → 400; chữ có dấu NFC, ký tự ghép NFD, CJK, tiếng Ả Rập (RTL), ZWJ gia đình → 201, lưu đúng |
| TC-55 | PASS | `p2-tc55.txt` | 6 trường chuỗi x 13 giá trị (`12345678`, `0`, `1.5`, `true`, `false`, `null`, `""`, `[]`, `["a"]`, `{}`, `{"a":1}`, `1e3`, số 26 chữ số): không có 500, không có 201 sai. Số/boolean/mảng/đối tượng/số thực → `400 VALIDATION_ERROR`; `null` và `""` → `400` kèm `details.<trường>` "bắt buộc" (riêng `password=""` báo "ít nhất 8 ký tự"); `confirmPassword=""` → `400 PASSWORD_MISMATCH` (đúng thứ tự: cấu trúc hợp lệ rồi mới so khớp). Số 12345678 cho password không còn bị ép thành chuỗi. Không tạo user nào |
| TC-56 | PASS | `p2-tc56.txt` | Khóa trùng (`username` hai lần khác và giống giá trị, `password` hai lần) → 400; `{...}xyz`, `{...}{...}`, `{...},`, `{...} abc` → 400; trường lạ `roles` → 400; thân rỗng, `[]`, `"x"`, `null`, `123`, JSON cụt → 400; khoảng trắng/xuống dòng sau JSON → 201 (đúng, không phải dữ liệu thừa) |
| TC-57 | PASS | `p2-tc57-58.txt` | `POST /api/v1/auth/login`, `/auth/anything`, `/auth`, `/auth/` → `401 UNAUTHORIZED` dạng bao. **Hành vi dấu `/` cuối:** `POST /api/v1/auth/register/` → 401 (cũng `register//`, `register.json`, `Register` hoa, `register;x=1`, `/auth/register`, `/api/auth/register`). `GET/PUT/DELETE/PATCH/OPTIONS` tới register → 401. `GET /actuator/health` → 200, `/actuator/info` → 401. Lưu ý: `POST /api/v1/auth/%72egister` (mã hóa phần trăm của chữ `r`) → 201, vì sau giải mã là đúng đường dẫn đăng ký; không phải đường vòng quyền (cùng endpoint, cùng validation) |
| TC-58 | PASS | `p2-tc57-58.txt` | `Password1` vs `password1` và ngược lại → `400 PASSWORD_MISMATCH`; thừa khoảng trắng cuối, `ß` vs `SS`, `i` vs `İ`, NFC vs NFD (`é`) → đều `PASSWORD_MISMATCH` (so khớp từng code point, không chuẩn hóa); khớp chính xác → 201 |
| TC-59 | PASS | `p2-tc59-db.txt` | `X-Forwarded-For: 203.0.113.9`, `Forwarded: for=203.0.113.10`, `X-Real-IP`, chuỗi XFF nhiều địa chỉ, `X-Forwarded-Host/Proto` → 201; `ip_address` của cả 27 sự kiện là `0:0:0:0:0:0:0:1` (địa chỉ nguồn thật); không giá trị `203.0.113.*` nào trong `ip_address`, `user_agent`, `metadata`. Mỗi user có đủ 1 `user_roles` và 1 `USER_REGISTERED` (kiểm: 0 user mồ côi) |
| TC-60 | PASS | `p2-tc60-log.txt` | Log khởi động (profile dev): 0 dòng `Using generated security password`; ứng dụng lên bình thường (1,9 giây); `401` cho endpoint khác không đổi; không có bean `UserDetailsService` (test `noDefaultUserDetailsServiceExists`). Cả phiên `curl`: 0 ERROR, 0 stack trace, 0 lần mật khẩu thử xuất hiện trong log; chỉ có WARN nghiệp vụ `PASSWORD_MISMATCH` / `USERNAME_ALREADY_EXISTS` và một WARN của Hikari do máy ngủ (không liên quan) |

## Quyết định "từ chối NUL trong mật khẩu" — đánh giá

- **Hành vi thật:** `password` có NUL (đầu, giữa, cuối, 8 NUL) → `400 VALIDATION_ERROR`, `details.password` = "Mật khẩu không được chứa ký tự NUL"; không băm, không 500, không lộ mật khẩu. `password` hợp lệ nhưng `confirmPassword` có NUL → `PASSWORD_MISMATCH` (không băm gì). Mật khẩu có tab/xuống dòng/DEL/C1, tiếng Việt có dấu, 18 emoji (đúng 72 byte), 8 dấu cách → 201 và hash BCrypt `$2a$10$` 60 ký tự; 19 emoji (76 byte) → 400 `PASSWORD_TOO_LONG`. Hash của `Password1` kiểm lại bằng `crypt()` của pgcrypto: khớp.
- **Đánh giá: hợp lý, không phá hợp đồng.** Hợp đồng "không trim, không tự cắt/biến đổi" nói về mật khẩu *được nhận*; từ chối ra `400` là quy tắc xác thực rõ ràng chứ không biến đổi thầm lặng. Lý do an toàn đứng vững: BCrypt của Java không cắt tại NUL nhưng triển khai C/PHP có, nên một hash từ mật khẩu NUL có thể xác minh sai ở nơi khác. Phạm vi từ chối hẹp (chỉ NUL; ký tự điều khiển khác vẫn được phép). Tài liệu đã ghi lại ở `api-design-java-api.md` (dòng 134) và có `PASSWORD_INVALID` trong bảng mã.
- **Đường nào cho NUL vào hash?** Không còn: `password` bị chặn ở validator; `confirmPassword` chỉ so sánh, không bao giờ băm hay lưu; mutation M11 (bỏ kiểm NUL) làm đỏ `PasswordValidatorTest.rejectsNul` và `RegisterApiIntegrationTest.passwordWithNulIsRejected`.
- **Lỗ hổng nhỏ khác cùng họ (P3, xem phát hiện F2):** surrogate lẻ `\ud800` trong mật khẩu vẫn được nhận (201) nhưng bị mã hóa UTF-8 thành `?` trước khi băm, tức là mật khẩu `Pass\ud800word1` thực chất băm thành `Pass?word1`; đó chính là loại biến đổi thầm lặng mà hợp đồng muốn tránh (đăng nhập sau này với `Pass?word1` sẽ qua).
- **`RegisterRequest.toString()`**: in `RegisterRequest[username=..., email=...]`, không có mật khẩu/xác nhận/SĐT/họ tên; test `RegisterRequestTest.toStringNeverPrintsPasswords` xanh; mutation không cần thêm. Log cả phiên có 0 lần xuất hiện mật khẩu thử.

## Jackson chặt trên toàn cục (mục 3)

- `curl` xác nhận ở TC-55/TC-56: mọi kiểu sai đều ra `400 VALIDATION_ERROR` dạng bao, không 500, không 201 sai.
- Phạm vi toàn cục: `StrictJsonConfig` đặt `CoercionConfig` cho `LogicalType.Textual` ở `ObjectMapper` dùng chung nên áp mọi endpoint; hiện chỉ có một endpoint thân JSON công khai nên không thể `curl` thêm endpoint khác ở tầng thật (`PUT/POST` khác đều `401` do `denyAll`). Phần này được kiểm bằng test: `ApiEnvelopeTest.unknownPropertyIsRejectedAndNothingRuns` (controller thử), mutation M06b đỏ cả `ApiEnvelopeTest` lẫn `RegisterApiIntegrationTest`. JSON hợp lệ vẫn qua (control 201 nhiều lần; khoảng trắng sau JSON và BOM UTF-8 đầu thân được chấp nhận, `p2-tc56.txt`). **Chưa kiểm bằng `curl`** việc cấu hình này không làm hỏng endpoint nào khác vì chưa có endpoint nào khác mở.
- Hành vi lạ nhỏ: `details` là `{}` cho mọi lỗi cấp JSON (kiểu sai, khóa trùng, dữ liệu thừa, trường lạ, thân rỗng): client không biết trường nào sai. Hợp lý theo "không chứa giá trị đã nhập", nhưng kém thân thiện (F4).

## Phá thử (mutation) trên bản sao — `qa-evidence/p2-mutation-results.txt`

Baseline bản sao: 460 test, 0 lỗi. Mỗi mutation chạy `sh ./mvnw -B test`.

| # | Mutation | Kết quả | Test đỏ |
|---|---|---|---|
| M01 | bỏ `@ValidFullName`, về `@Size(1,150)` | BỊ BẮT | `fullNameIsCountedInCodePoints`, `fullNameWithControlCharactersIsRejected`, `RegisterRequestTest.reportsFieldSpecificMessageCodes` |
| M02 | bỏ kiểm `isISOControl` | BỊ BẮT | `FullNameValidatorTest.rejectsControlCharacters`, `fullNameWithControlCharactersIsRejected` |
| M03 | đếm bằng `length()` thay `codePointCount` | BỊ BẮT | `FullNameValidatorTest.countsCodePointsNotUtf16Units`, `fullNameIsCountedInCodePoints` |
| M04 | bỏ `CoercionConfig` (Float và Boolean) | BỊ BẮT | `scalarCoercionIsDisabled` (5 ca) |
| M04b / M04c | bỏ riêng Boolean / riêng Float | BỊ BẮT | `scalarCoercionIsDisabled` (1 ca mỗi lần) |
| M05 | `fail-on-trailing-tokens=false` | BỊ BẮT | `duplicateKeysAndTrailingTokensAreRejected` |
| M06 | `strict-duplicate-detection=false` | BỊ BẮT | `duplicateKeysAndTrailingTokensAreRejected` |
| M06b | `fail-on-unknown-properties=false` | BỊ BẮT | `ApiEnvelopeTest.unknownPropertyIsRejectedAndNothingRuns`, `unknownFieldsAreRejected` |
| M07 | bỏ `exclude` `UserDetailsServiceAutoConfiguration` | BỊ BẮT | `ApplicationIntegrationTest.noDefaultUserDetailsServiceExists` |
| M08 | tin `X-Forwarded-For` | BỊ BẮT | `forwardedHeadersAreIgnoredForTheEventIp` |
| M09 | `permitAll` rộng `POST /api/v1/auth/**` | BỊ BẮT | `onlyRegisterUnderAuthIsOpen` (6 ca) |
| M09b | `permitAll` mọi phương thức cho `/auth/register` | BỊ BẮT | `malformedRequestsUseEnvelope` |
| M10 | `equalsIgnoreCase` so khớp mật khẩu | BỊ BẮT | `passwordMatchIsCaseSensitive` |
| M11 | bỏ kiểm NUL trong mật khẩu | BỊ BẮT | `PasswordValidatorTest.rejectsNul`, `passwordWithNulIsRejected` |
| M12 | `strip()` mật khẩu | BỊ BẮT | `AuthRegistrationServiceTest.*` (2), `RegisterApiIntegrationTest.*` |
| M13 | bỏ kiểm rỗng trong `FullNameValidator` | BỊ BẮT | `FullNameValidatorTest.rejectsBlank` |

**17/17 mutation bị bắt; không có mutation nào lọt.** Ba mutation tồn đọng của Phase 1 (M09a, M14, M35) nay tương ứng M09/M10/M08 và đều đỏ. Hai điểm yếu nhỏ: M09b chỉ bị bắt bởi một test không hiển nhiên (`malformedRequestsUseEnvelope`) và M07 chỉ bị bắt bởi test kiểm *bean* (không có test đọc dòng log); ở tầng thật tôi đã xác nhận dòng log không còn (TC-60).

## Xác nhận khác

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-52 (Phase 2) | PASS | `p2-mvn-verify-summary.txt` | `sh ./mvnw -B clean verify` trên cây thật (đã dừng ứng dụng trước): **460 test, 0 lỗi, 0 lỗi, 0 bỏ qua**, BUILD SUCCESS; `ModuleBoundaryTest` 3/3 xanh |
| DOC-1 | PASS | — | Không còn câu "cần chỉnh TC nếu muốn 405" trong `api-design-java-api.md` (dòng 131 nay chỉ ghi 401); `grep` còn 405 chỉ ở mô tả TC-41 "không phải 405" |
| DOC-2 | PASS (có ghi chú) | — | Không có liên kết Markdown nào tới `Register.md`; `use-case.md`, `api-design-java-api.md` và toàn bộ `backend/` có 0 nhắc. Còn nhắc tên file dạng văn bản (không liên kết) ở ticket 0028, ADR 0015 dòng 59, `test-cases.md` và `qa-report.md` (lịch sử); chấp nhận được |
| JAVADOC-1 | PASS (main) / ghi chú (test) | — | Quét tự động mã chính viết tay Phase 2 (`FullNameValidator`, `ValidFullName`, `PasswordValidator`, `ValidPassword`, `StrictJsonConfig`, `ErrorCode`): 11 khai báo, 0 thiếu Javadoc. Test: xem F7 |

## QA-NN của riêng qa (Phase 2)

| ID | Status | Evidence | Notes |
|---|---|---|---|
| QA-14 | FAIL (P3) | `p2-tc54b.txt` | `fullName` chỉ gồm U+00A0 (NBSP) → **201**, lưu `c2a0` (tên hiển thị trống). `String.strip()`/`isBlank()` của Java không coi NBSP là khoảng trắng; U+3000 thì bị cắt đúng và trả 400 |
| QA-15 | FAIL (P3) | `p2-tc54b.txt`, `p2-tc59-pw-extra.txt` | Surrogate lẻ `\ud800`: `fullName` → 201 nhưng DB lưu `A?B` (hex `413f42`); `password` → 201 và băm theo `?` (biến đổi thầm lặng). Không 500. Nên từ chối surrogate lẻ ở validator (400) cho `fullName` và `password` |
| QA-16 | PASS | `p2-tc54b.txt` | U+2028 / U+2029 trong `fullName` → 201, lưu nguyên (không phải ký tự điều khiển ISO). Ghi nhận: có thể gây lỗi hiển thị/log nhiều dòng; không chặn |
| QA-17 | PASS | `p2-tc59-pw-extra.txt` | Username chứa chữ Cyrillic giống ASCII (`аdmin`, `аdmin1`), email có Cyrillic, SĐT chữ số toàn góc/Ả Rập-Ấn → đều 400 đúng trường; NUL trong email/username/SĐT → 400 đúng trường |
| QA-18 | PASS | `p2-tc56.txt` | BOM UTF-8 ở đầu thân: Jackson bỏ qua, request xử lý bình thường (kết quả 409 vì username trùng, chứng tỏ đã phân tích được) |
| QA-19 | PASS | `p2-tc55.txt` | Số rất lớn (26 chữ số), `1e3`, `0`, `false` cho mọi trường chuỗi → 400 `VALIDATION_ERROR`, không 500 |
| QA-20 | PASS | `p2-tc59-pw-extra.txt` | `confirmPassword` chứa NUL (mật khẩu hợp lệ) → `PASSWORD_MISMATCH`; không có hash nào tạo ra |

## Phát hiện Phase 2 (không chặn; đề nghị PM ghi nhận)

- **F1 (P3, QA-14):** NBSP-only được nhận làm `fullName` hợp lệ. Gợi ý: kiểm `value.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))`, hoặc dùng `\p{Z}`/`\h`.
- **F2 (P3, QA-15):** surrogate lẻ lọt qua: `fullName` bị ghi `?`; `password` bị biến đổi thầm lặng trước khi băm. Gợi ý: từ chối surrogate lẻ (400) cho cả hai trường.
- **F3 (thông tin):** U+2028/U+2029 trong `fullName` được nhận.
- **F4 (thông tin):** lỗi JSON cấp độ cấu trúc trả `details: {}`, client không biết trường nào sai.
- **F5 (thông tin):** `/api/v1/auth/%72egister` truy cập được endpoint đăng ký (đúng, cùng endpoint); `register/` và `register;x=1` trả 401.
- **F6 (thông tin):** `OPTIONS` tới register (không kèm `Origin`) → 401; CORS thật từ trình duyệt vẫn chưa kiểm (ngoài phạm vi, như Phase 1).
- **F7 (P3, quy ước Javadoc):** `coding-conventions` mục 53 yêu cầu Javadoc cho mọi class và method viết tay. Quét tự động mã test thấy thiếu: class `ApplicationIntegrationTest` và hai test `flywayCreatesOneSchemaPerModule`, `everythingElseIsDeniedWithEnvelope`; trong `RegisterApiIntegrationTest` thiếu ở các hàm hỗ trợ (`clean`, `restore`, `wipe`, `valid`, `with`, `register`, `count`, `assertError`, `insertDeletedUser`, `rawPost`, `runParallel`, `countOf`, và hai nhà cung cấp tham số `validBoundaryBodies`, `invalidFields`) và `RegisterRequestTest.valid`. Phần lớn từ Phase 1; riêng test Phase 2 mới (TC-53..60) đều có Javadoc. Mã chính sạch.

## Not verified (Phase 2)

- Không có endpoint JSON công khai nào khác để `curl` kiểm tác động toàn cục của `StrictJsonConfig` (chỉ kiểm bằng test và mutation).
- Tên người dùng/email trùng bắt đồng thời và các ca song song (đã kiểm ở Phase 1, không lặp lại).
- Profile `prod`, HTTPS, reverse proxy thật, CORS thật từ trình duyệt.
- Đăng nhập bằng mật khẩu đã lưu (chưa có API đăng nhập); chỉ xác minh hash `Password1` bằng `crypt()`.
- `User-Agent` 20000 ký tự (QA-07, ngoài phạm vi ticket theo mục "Ngoài phạm vi").

## Số liệu và dọn dẹp (Phase 2)

- **TC-53..TC-60: 8 passed / 0 failed / 0 blocked.** Xác nhận thêm: 3 passed (TC-52 P2, DOC-1, DOC-2) + QA-16..20 passed (5), QA-14/QA-15 failed (P3, không đổi verdict).
- 17/17 mutation bị bắt. `clean verify`: 460 test, 0 lỗi.
- Container `qa-pg-0028b` đã xóa; cổng 8081 và 55440 trống; không còn tiến trình `spring-boot:run`/`ShopSphereApplication`; không còn container Docker nào.
- Cây `backend/` không đổi do QA: băm nội dung (bỏ `target/` và `.idea/`) trước và sau đều `015aa4e2badabb9b3dd3f7408f522e4dbe895419` (151 file). `clean verify` chỉ tạo lại `target/`.
- Evidence Phase 2 (`qa-evidence/`): `p2-tc53.txt`, `p2-tc54.txt`, `p2-tc54b.txt`, `p2-tc55.txt`, `p2-tc56.txt`, `p2-tc57-58.txt`, `p2-tc59-db.txt`, `p2-tc59-pw-extra.txt`, `p2-tc60-log.txt`, `p2-mutation-results.txt`, `p2-mvn-verify-summary.txt`, `p2-cleanup.txt`. Mật khẩu trong evidence là mật khẩu thử; không có `Authorization`/token/cookie.

---

# Phase 3 — kiểm TC-61..63 (surrogate lẻ, khoảng trắng Unicode, ký tự tàng hình), 2026-12-23

**Ticket:** [0028](../../backlog/0028-identity-register-api.md) · **Verdict (Phase 3):** PASS · **Ngày:** 2026-12-23 · **Người kiểm:** `qa`
**Phần Phase 1 (52/52) và Phase 2 (8/8) ở trên giữ nguyên, không sửa.** Chạy cùng đợt với ticket 0030 nên mọi request `/api/**` đều kèm `X-Client-Message-Id: anonymous-<17 chữ số UTC>` (báo cáo chung: [0030 qa-report](../backlog-0030-logging-and-request-correlation/qa-report.md), mục (C)).

## Môi trường
Postgres 16 tạm `qa-pg-0030` (cổng 55441, đã xóa), ứng dụng `sh ./mvnw -B spring-boot:run` profile dev cổng 8081. Body gửi bằng **`curl --data-binary @file`** (JSON thô, chuỗi `\uXXXX` nguyên văn nên Jackson, không phải shell, giải mã), kiểm lại bằng `psql` (`hex` của `full_name`, `crypt()` của hash). Script: một lượt ~60 ca, kết quả trong `qa-evidence/p3-tc61-63-curl.txt` và `p3-tc61-63-psql.txt`.

## Kết quả

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-61 | PASS | `p3-tc61-63-curl.txt`, `p3-tc61-63-psql.txt` | `fullName` `"A\ud800B"`, `"A\udc00B"`, `"AB\ud800"`, `"\udc00AB"`, hai high liền nhau, cặp đảo (low rồi high) → **400** `VALIDATION_ERROR` `details.fullName`; `password` `"abcd\ud800efghij"` và `"abcd\udc00efghij"` → 400 `details.password` ("surrogate lẻ"); `confirmPassword` lẻ (mật khẩu hợp lệ, kể cả mật khẩu emoji) → 400 `PASSWORD_MISMATCH` (nhất quán: không bao giờ nhận); `password`+`confirmPassword` cùng lẻ → 400 `details.password`; `fullName` và `password` cùng lẻ → hai khóa lỗi. Byte UTF-8 của surrogate (`ED A0 80`) và byte `FF` thô → 400 `VALIDATION_ERROR` (Jackson), không 500. **Emoji hợp lệ** ở `fullName` (`Nguyễn 😀`) và mật khẩu (`Pass😀word1`) → **201**; `psql`: `full_name` hex `4e677579e1bb856e20f09f9880` (đúng UTF-8, không `?`), hash `$2…` dài 60, `crypt('Pass😀word1', hash) = hash` là **true**, `crypt('Pass?word1', hash)` **false** (mật khẩu không bị đổi thầm lặng). `users` có `cuser%`/`raw%` (các ca bị từ chối) = **0**; `full_name like '%?%'` = **0** |
| TC-62 | PASS | idem | `fullName` chỉ gồm U+00A0 (một và ba ký tự), U+2007, U+202F, U+3000, khoảng trắng thường, hỗn hợp, rỗng, tab, U+1680, U+2003 → 400 `details.fullName` = "Trường này là bắt buộc"; U+0085 (NEL) → 400 (thông điệp ký tự điều khiển). `" Nguyễn "` bao hai đầu bằng NBSP → **201**, lưu `Nguyễn` (hex `4e677579e1bb856e`, 6 ký tự); `U+3000 U+202F Tran Thi B U+202F U+3000` → 201, lưu `Tran Thi B` đã cắt hai đầu |
| TC-63 | PASS | idem | U+2028, U+2029, U+200B, U+FEFF (giữa và đầu), U+202E (giữa và cuối), U+00AD, U+2060, U+200E, NUL, LF, U+0085, U+009F ở giữa tên → 400 `details.fullName`. **ZWJ giữa hai emoji** (`👨‍👩‍👧`) → **201** (hex `f09f91a8e2808d…`, 5 điểm mã); ZWJ ở đầu, ở cuối, hai ZWJ liền nhau, cạnh khoảng trắng (hai phía), ZWNJ+ZWJ liền nhau → 400; tên Ba Tư có ZWNJ giữa hai chữ (`می‌خواهم`) → 201; tiếng Việt dấu tổ hợp, CJK, CJK có U+3000 ở giữa, `❤️` (U+FE0F), cờ `🇻🇳`, màu da `👍🏽`, Hindi `क्‍ष` (ZWJ giữa hai chữ) → 201; tên đúng 150 điểm mã emoji → 201 (`char_length` 150), 151 → 400. **Quyết định ghi rõ:** ZWJ (U+200D) của emoji ghép **không** bị chặn nhầm; chuỗi thẻ cờ (`🏴󠁧󠁢󠁥󠁮󠁧󠁿`, các ký tự thẻ U+E0067… thuộc `Character.FORMAT`) **bị từ chối** (đúng Javadoc của `FullNameValidator`: "thẻ emoji"); cờ Anh/Scotland/Wales vì thế không dùng được làm tên, hệ quả có chủ đích, đề nghị Owner biết |

**Counts (TC-61..63): 3 passed / 0 failed / 0 blocked.**

## Phá thử (mutation) cho Phase 3 — đều **bị bắt** (738 test mỗi lần)
- MC1 bỏ kiểm surrogate lẻ ở `PasswordValidator` → 7 lỗi (`PasswordValidatorTest`, `RegisterRequestTest`, `RegisterApiIntegrationTest`).
- MC2 bỏ `UnicodeText.strip` (dùng `String.strip`) → 2 lỗi (`RegisterRequestTest`, `RegisterApiIntegrationTest`).
- MC3 chặn nhầm ZWJ/ZWNJ hợp lệ → 5 lỗi (`FullNameValidatorTest`, `RegisterApiIntegrationTest`).
- MC4 bỏ kiểm surrogate lẻ ở `fullName` → 11 lỗi. MC5 cho ZWJ ở mọi vị trí → 6 lỗi. MC6 bỏ chặn U+2028/2029 → 4 lỗi. MC7 `isSpace` chỉ `Character.isWhitespace` (NBSP lọt) → 15 lỗi.
- Chi tiết: `../backlog-0030-logging-and-request-correlation/qa-evidence/mutation-results.txt`.

## Hồi quy 0028 chạy kèm
`RegisterApiIntegrationTest` 140/140 (HTTP thật) ở cả 3 lần `clean verify` (738 test, 0 lỗi); `curl` thật: 201, 409 username/email (`a3` của 0030), 400 validation, 10 đăng ký song song cùng username = 1×201 + 9×409; metadata `USER_REGISTERED` luôn có `clientMessageId` (33/33), không có `requestId`.

## Not verified (Phase 3)
- Đăng nhập bằng mật khẩu emoji đã lưu (chưa có API đăng nhập); chỉ xác nhận hash bằng `crypt()` của pgcrypto.
- Tên có ký tự Unicode mới (sau Unicode của JDK 21) và chuẩn hóa NFC/NFD (không kiểm; hai dạng `Nguyễn` tổ hợp/dựng sẵn được lưu như đã gửi, không chuẩn hóa).

## Số liệu và dọn dẹp (Phase 3)
Container `qa-pg-0030` đã xóa; cổng 8081 và 55441 trống; cây `backend/` không đổi (băm trước/sau `ea051833a716bba3ed644214eb6ce239a39179e9`, 171 file). Evidence: `p3-tc61-63-curl.txt`, `p3-tc61-63-psql.txt`.
