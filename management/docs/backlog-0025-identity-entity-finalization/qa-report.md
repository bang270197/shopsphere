# QA report — Identity: hoàn thiện entity (ticket 0025)

**Ticket:** [backlog/0025-identity-entity-finalization.md](../../backlog/0025-identity-entity-finalization.md) · **Test cases:** [test-cases.md](test-cases.md)
**Verdict:** PASS
**Date:** 2026-12-22 · **Verifier:** `qa` (độc lập, black-box; không sửa mã sản phẩm, không chạy git)
**Counts:** 30 passed / 0 failed / 0 blocked (TC-01..TC-30) · QA-01..QA-15: 15 ghi nhận, 0 làm đổi verdict (xem "Phát hiện")

## Môi trường và cách chạy
- Postgres 16.16 tạm: `docker run -d --name qa-pg-0025 -e POSTGRES_DB=shopsphere -e POSTGRES_USER=qa -e POSTGRES_PASSWORD=<tạm> -p 55435:5432 postgres:16` (DB `fresh` tạo thêm trong container để áp V1+V2 sạch cho TC-07).
- Ứng dụng: `sh ./mvnw -B -q spring-boot:run -Dspring-boot.run.profiles=dev` trong `backend/`, `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` trỏ vào container, Java 21 (`JAVA_HOME` openjdk@21), cổng 8081. Log: Flyway "Successfully applied 2 migrations ... now at version v2", Hibernate `validate` qua (ứng dụng khởi động trong 2,0 s), `GET /actuator/health` trả `{"status":"UP"}` ([health.txt](qa-evidence/health.txt), [flyway.txt](qa-evidence/flyway.txt)).
- Test Java: `sh ./mvnw -B test -Dtest='UserBehaviorTest,...'` (79 test, [mvn-targeted-tests.log](qa-evidence/mvn-targeted-tests.log)) và `sh ./mvnw -B clean verify` (94 test, [mvn-clean-verify.log](qa-evidence/mvn-clean-verify.log)). Test tích hợp dùng Testcontainers (Postgres riêng của test), độc lập với container ở trên.
- Dọn dẹp: container `qa-pg-0025` đã xóa, tiến trình Maven/Java đã dừng; xác nhận cổng 8081 và 55435 không còn LISTEN. Mật khẩu sinh tự động của Spring trong log Maven đã bị che (`[REDACTED]`).
- Ghi chú: `management/decisions/ShopSphere_Identity_Access_Database_Design_v1.0.md` không có trong repo; liên kết tới nó trong tài liệu dữ liệu bị chết. Theo yêu cầu PM, **không** tính là lỗi của ticket này.

## Kết quả TC (BA)

SQL thật trên Postgres: bằng `psql` qua `docker exec`; mỗi lần từ chối ghi đúng tên constraint (hàm `pg_temp.try` bắt `constraint_name`). File chính: [tc01-10-sql.txt](qa-evidence/tc01-10-sql.txt) (lượt đầu, stdout/stderr của psql xen kẽ nhau nên khó đọc) và [tc03-06-10-qa-sql.txt](qa-evidence/tc03-06-10-qa-sql.txt) (lượt sạch, từng câu một dòng kết quả).

| ID | Pri | Status | Evidence | Ghi chú |
|---|---|---|---|---|
| TC-01 | P0 | PASS | `tc01-10-sql.txt`: `information_schema.columns` | Đúng 16 cột theo thứ tự trong ticket; `full_name varchar(150)` và `phone varchar(10)` NOT NULL; `gender varchar(10)` và `birth_date date` nullable. |
| TC-02 | P0 | PASS | `tc01-10-sql.txt` | Chèn `0912345678` / `FEMALE` / `1990-05-20`: `INSERT 0 1`, đọc lại đúng, `status = ACTIVE`. |
| TC-03 | P0 | PASS | `tc03-06-10-qa-sql.txt` | `091234567` (9 số), `1912345678`, `09123456a8`: cả ba `23514 constraint=ck_users_phone`. |
| TC-04 | P1 | PASS | `tc03-06-10-qa-sql.txt` | `gender='X'` -> `ck_users_gender`. |
| TC-05 | P1 | PASS | `tc01-10-sql.txt` | Hai user cùng `0900000000`: `INSERT 0 2`, count = 2. |
| TC-06 | P1 | PASS | `tc03-06-10-qa-sql.txt` | Thiếu `full_name` / `phone`: `23502` null value in column "full_name" / "phone" (NOT NULL; NOT NULL không có tên constraint riêng). |
| TC-07 | P0 | PASS | [tc07-schema-fresh-db.txt](qa-evidence/tc07-schema-fresh-db.txt) (DB sạch áp V1+V2) | 6 bảng (`permissions, role_permissions, roles, user_roles, user_security_events, users`); 3 vai trò hệ thống (`CUSTOMER, STAFF, ADMIN`); 12 quyền; ma trận ADMIN 12 / CUSTOMER 3 / STAFF 3; đúng 4 FK (`user_roles` x2, `role_permissions` x2); 18 index/ràng buộc: `ux_users_username_lower`, `ux_users_email_lower`, `ux_roles_code`, `ux_permissions_code`, `ux_user_roles_active`, `ux_role_permissions_active` đều `WHERE deleted_at IS NULL`, `ix_*` giữ nguyên, check `ck_permissions_code`, `ck_user_security_events_result`, `ck_users_status`, `ck_users_failed_login_attempts` giữ nguyên. `V1` không đổi. |
| TC-08 | P0 | PASS | `tc01-10-sql.txt`; test `IdentityEnumTest.genderIsPersistedAsString` | SQL: cột đọc ra chuỗi `FEMALE`. Java: `Gender.values()` có 3 giá trị, JDBC đọc `FEMALE`, đọc lại entity ra `Gender.FEMALE`. |
| TC-09 | P0 | PASS | `tc01-10-sql.txt`; `IdentityEnumTest.securityEventTypeHasElevenValuesIncludingRegistered`, `registeredEventIsPersisted` | SQL: chèn `event_type='REGISTERED'` thành công (DB không check `event_type`). Java: đúng 11 giá trị (`containsExactlyInAnyOrder`), lưu sự kiện qua repository rồi đọc cột bằng JDBC. |
| TC-10 | P1 | PASS | `tc03-06-10-qa-sql.txt`; `IdentityEnumTest.genderCheckConstraintMatchesEnum` | `MALE`, `FEMALE`, `OTHER`, `NULL` được nhận; `UNKNOWN`, `female`, `''` -> `ck_users_gender`. Test so tập giá trị trong định nghĩa constraint với tên enum. |
| TC-11 | P0 | PASS | `UserBehaviorTest` | Xem bảng ánh xạ. |
| TC-12 | P1 | PASS | `UserBehaviorTest` | Như trên. |
| TC-13 | P0 | PASS | `UserBehaviorTest` | Như trên. |
| TC-14 | P0 | PASS | `UserBehaviorTest` | Như trên. |
| TC-15 | P0 | PASS | `UserBehaviorTest`; `edge-probe-output.txt` QA-08 | Như trên, thêm kiểm biên nano giây. |
| TC-16 | P0 | PASS | `UserBehaviorTest` | Như trên. |
| TC-17 | P1 | PASS | `UserBehaviorTest`; `edge-probe-output.txt` QA-06 | `maxAttempts=1`: lần đầu trả `true`, `lockedUntil = now+15m`, bộ đếm 0. |
| TC-18 | P1 | PASS | `UserBehaviorTest` | Như trên. |
| TC-19 | P0 | PASS | `UserBehaviorTest` | Như trên. |
| TC-20 | P0 | PASS | `UserBehaviorTest`; `edge-probe-output.txt` QA-09 | Như trên. |
| TC-21 | P0 | PASS | `UserBehaviorTest`; `edge-probe-output.txt` QA-10 | Như trên. |
| TC-22 | P0 | PASS | `UserBehaviorTest` | Như trên. |
| TC-23 | P1 | PASS | `UserBehaviorTest`; `edge-probe-output.txt` | Như trên; xem phát hiện F-03 (NBSP). |
| TC-24 | P0 | PASS | `UserBehaviorTest`, `UserToStringTest`; `edge-probe-output.txt` | `toString` trên user có id: `User(super=BaseEntity(id=...), username=alice, email=a@x.com, status=LOCKED)`; không lộ hash cũ/mới, SĐT cũ/mới, họ tên, tên trường `passwordHash`/`phone`/`fullName`/`gender`/birth. |
| TC-25 | P0 | PASS | `RoleBehaviorTest` | Như trên. |
| TC-26 | P1 | PASS | `RoleBehaviorTest` | Như trên. |
| TC-27 | P0 | PASS | `IdentityRepositoryTest.savesNewRoleAndFindsItByCode` | Như trên; xem F-06 (không assert `description`). |
| TC-28 | P0 | PASS | `AssignmentBehaviorTest.assignedAtIsNullBeforePersist`; `IdentityRepositoryTest.assignedAtIsSetOnPersistAndStaysOnUpdate` | Như trên. |
| TC-29 | P0 | PASS | `AssignmentBehaviorTest` | Như trên. |
| TC-30 | P0 | PASS | `mvn-clean-verify.log`, `health.txt`, `javadoc-scan.txt`, `doc-vs-migration-*.txt` | Xem mục TC-30. |

### Bảng TC <-> test (đã đọc mã từng test)

Cả 8 lớp test trong lệnh chạy xanh: `IdentityRepositoryTest` 13, `IdentityEnumTest` 11, `IdentitySchemaTest` 24, `UserToStringTest` 1, `UserBehaviorTest` 16, `AssignmentBehaviorTest` 3, `RoleBehaviorTest` 4, `BaseEntityTest` 7 = 79, 0 lỗi.

| TC | Test | Đánh giá assert |
|---|---|---|
| TC-11 | `UserBehaviorTest.newUserHasDefaults`, `constructorRejectsNulls` | Đủ: ACTIVE, bộ đếm 0, `lockedUntil/gender/birthDate` null; mỗi trong 5 tham số null đều thử riêng ra `NullPointerException`. |
| TC-12 | `updateProfileChangesFourFieldsAndAllowsNulls`, `updateProfileRejectsNullRequiredFields` | Đủ; kiểm cả không đổi trường khi bị từ chối. |
| TC-13 | `failuresBelowThresholdDoNotLock` | Đủ: vòng 1..4, trả `false`, bộ đếm = i, `lockedUntil` null, `ACTIVE`. |
| TC-14 | `fifthFailureLocksTemporarily` | Đủ: `true`, `lockedUntil == NOW+15m`, bộ đếm 0, `ACTIVE`. |
| TC-15 | `temporaryLockExpiresNaturally` | Đủ: trước mốc 1 s (khóa, không login), đúng mốc (không khóa, login), sau mốc. Probe thêm xác nhận biên 1 ns. |
| TC-16 | `loginSuccessResetsCounters` | Đủ (3 lần sai trước đó, bộ đếm = 3 thật sự được xóa). |
| TC-17 | `thresholdOneLocksOnFirstFailure` | Đủ. |
| TC-18 | `recordLoginFailureRejectsInvalidArguments` | Đủ: max 0, -1; lockFor ZERO, âm; now null; lockFor null; rồi kiểm bộ đếm 0 và không khóa. Chỉ kiểm "không đổi" sau cả chuỗi, không sau từng lệnh gọi (xem F-06). |
| TC-19 | `disableAndLockBlockLogin` | Đủ. |
| TC-20 | `activateUnlocksAndResetsCounters` | Đủ: dựng được trạng thái LOCKED + khóa tạm + bộ đếm 1 (khóa bằng max=1 rồi sai thêm 1 lần với max=5), sau `activate` cả ba đã sạch và `canLogin` = true. |
| TC-21 | `softDeletedUserCannotLogin` | Đủ: xác nhận `status` vẫn ACTIVE nhưng `canLogin` = false. |
| TC-22 | `changePasswordSetsHashAndTimestamp` | Đủ. |
| TC-23 | `changePasswordRejectsBlankHash` | Đủ cho `""`, `"   "`, null hash, null now; kiểm hash cũ `x` và `passwordChangedAt` null không đổi. Không phủ blank kiểu Unicode (F-03). |
| TC-24 | `UserBehaviorTest.toStringNeverLeaksSensitiveFields`, `UserToStringTest` | Có thật sự dùng chuỗi nhạy cảm sau mọi thao tác. Yếu một điểm: kiểm "có id" không có trong test (id null trước khi lưu); QA đã tự kiểm bằng probe với id gán qua reflection: có id. |
| TC-25 | `RoleBehaviorTest.constructorSetsFields`, `constructorRejectsNullCodeAndName` | Đủ; kiểm `description` null được. |
| TC-26 | `updateDetailsAndChangeAssignableKeepCodeAndSystem`, `updateDetailsRejectsNullName` | Đủ. |
| TC-27 | `IdentityRepositoryTest.savesNewRoleAndFindsItByCode` | Chạy trên Postgres Testcontainers thật; `saveAndFlush`, rồi `findByCodeAndDeletedAtIsNull`; so id, name, system, assignable, `createdAt != null`. Không assert `description` (F-06). |
| TC-28 | `assignedAtIsNullBeforePersist` (cả `UserRole`, `RolePermission`) và `assignedAtIsSetOnPersistAndStaysOnUpdate` | Đủ: trước lưu null, sau lưu có giá trị; sau thu hồi và lưu lại, cột DB và đối tượng giữ nguyên giá trị đầu. |
| TC-29 | `userRoleRevoke`, `rolePermissionRevoke` | Đủ. |
| TC-08/09/10 | `IdentityEnumTest` | Đủ (xem hàng trên). |
| TC-01..06 | `IdentitySchemaTest.usersHasSixteenColumnsWithProfile`, `acceptsValidProfile`, `rejectsMalformedPhone`, `rejectsUnknownGender`, `allowsSamePhoneForDifferentUsers`, `rejectsMissingFullNameOrPhone` | Đủ, trùng kết quả SQL tay của QA. `rejectsMissingFullNameOrPhone` chỉ assert kiểu exception, không assert tên cột (yếu nhẹ; QA đã kiểm tên cột bằng psql). |

### TC-30 chi tiết
- `sh ./mvnw -B clean verify`: **BUILD SUCCESS, 94 test, 0 lỗi, 0 fail, 0 skipped** (kỳ vọng của ticket: >= 61 + test mới). `ModuleBoundaryTest` 3 test xanh, `ApplicationIntegrationTest` 3, `GlobalExceptionHandlerTest` 4, `ProductionSecretsGuardTest` 5. (Dòng `ERROR ... Unhandled exception` trong log là log chủ ý của test `GlobalExceptionHandlerTest`, không phải lỗi build.)
- `/actuator/health`: `{"status":"UP"}` trên DB tạm có Flyway V1+V2 và Hibernate `validate`.
- Javadoc tiếng Việt: quét tự động mọi khai báo class/interface/enum/method trong `identity/domain` và `identity/repository` ([javadoc-scan.txt](qa-evidence/javadoc-scan.txt)): 0 thiếu (một dòng "MISSING" cho `findEffectiveCodesByUserId` là báo sai của script vì Javadoc đứng trước khối `@Query` nhiều dòng; đã đọc tay, có Javadoc đầy đủ). Mọi file `.java` ở hai package (trừ `package-info.java`) có ký tự tiếng Việt có dấu. Enum `Gender` và `SecurityEventType.REGISTERED` có Javadoc từng hằng.
- Tài liệu dữ liệu và migration: so tự động mọi bảng trong `02-identity-data-model.md` mục 3 với `information_schema` của DB sạch: 55/55 cột trùng tên, kiểu, nullable, mặc định ([doc-vs-migration-columns.txt](qa-evidence/doc-vs-migration-columns.txt)); 18/18 tên index/constraint (`ux_/ix_/ck_`) trong tài liệu trùng với DB, không thừa không thiếu ([doc-vs-migration-constraints.txt](qa-evidence/doc-vs-migration-constraints.txt)). Mục 5 (11 sự kiện), mục 7 (enum), mục 10 (hành vi) khớp mã và test.

## Case QA của riêng tôi

| ID | Status | Evidence | Kết quả quan sát |
|---|---|---|---|
| QA-01 | ghi nhận | `tc03-06-10-qa-sql.txt` | `birth_date` ở DB nhận mọi giá trị: `2099-12-31` (tương lai), `9999-12-31`, `0001-01-01`, `1800-01-01`, `infinity`. Không có ràng buộc miền; validate phải ở service. |
| QA-02 | ghi nhận | `tc03-06-10-qa-sql.txt` | `full_name` rỗng `''` và `'   '` được DB nhận (chỉ NOT NULL); 151 ký tự -> `22001 value too long varchar(150)`; 150 ký tự và 150 ký tự tiếng Việt nhiều byte được nhận. Validate trống/độ dài phải ở service. |
| QA-03 | PASS | `qa03-05-sql.txt` | Hai user email/username khác hoa/thường: bị chặn bằng `ux_users_email_lower`/`ux_users_username_lower` khi bản đầu còn hiện hành; sau khi bản đầu xóa mềm thì thêm lại (khác hoa/thường) được; bản thứ ba cùng email lại bị chặn. Khớp tài liệu mục 3.1. |
| QA-04 | PASS | `qa03-05-sql.txt` | Lưu role trùng `code` hệ thống: `ADMIN` -> `ux_roles_code`; role mới `SUPPORT` được, lưu lần hai -> `ux_roles_code`. Lưu ý: index `ux_roles_code` phân biệt hoa/thường nên `admin` thường **được nhận** (xem F-05). |
| QA-05 | PASS | `qa03-05-sql.txt` | `locked_until` giữ độ chính xác micro giây (`10:15:00.123456+00`); `failed_login_attempts = -1` -> `ck_users_failed_login_attempts`. |
| QA-06 | PASS | `edge-probe-output.txt` | `recordLoginFailure` với `maxAttempts=1` lần đầu: `true`, bộ đếm 0, `lockedUntil = now+15m`. |
| QA-07 | ghi nhận | `edge-probe-output.txt` | Gọi lại `recordLoginFailure` khi đang khóa tạm: vẫn tính tiếp, `maxAttempts=5` thì cứ 5 lần sai khóa lại và đẩy `lockedUntil` ra xa (10:15:05, 10:15:10); `maxAttempts=1` thì mỗi lần kéo dài thêm. `status` luôn `ACTIVE`. Entity không tự chặn; service phải kiểm `canLogin` trước (đúng luồng trong use case UC-4). |
| QA-08 | PASS | `edge-probe-output.txt` | `lockedUntil == now`: `isTemporarilyLocked=false`, `canLogin=true`; `now = until - 1ns` bị khóa; `until + 1ns` không khóa. |
| QA-09 | PASS | `edge-probe-output.txt` | `lock()` rồi `activate()`: `ACTIVE`, `lockedUntil=null`, bộ đếm 0, `canLogin=true`; trước đó `canLogin=false`. |
| QA-10 | PASS | `edge-probe-output.txt` | User đã xóa mềm rồi `activate()`: `canLogin` vẫn `false`, `deletedAt` giữ nguyên. |
| QA-11 | ghi nhận | `edge-probe-output.txt` | Tràn thời gian: `recordLoginFailure(Instant.MAX, 1, 15m)` ném `DateTimeException`, và `Duration.ofSeconds(Long.MAX_VALUE)` với `max=1` ném `ArithmeticException`; **bộ đếm đã tăng trước khi ném** (counter=1/2, `lockedUntil=null`). Trái với tinh thần "không đổi trạng thái khi lỗi" nhưng chỉ cho đầu vào phi thực tế (F-02). `Instant.MIN` được nhận. |
| QA-12 | PASS | `edge-probe-output.txt` | `maxAttempts=Integer.MAX_VALUE`: trả `false`, không tràn. |
| QA-13 | ghi nhận | `edge-probe-output.txt` | `new Role("", "n", ...)` được entity nhận (chỉ chặn null); chuỗi rỗng phải chặn ở service. |
| QA-14 | ghi nhận | `edge-probe-output.txt` | Entity không chặn `updateDetails`/`changeAssignable` trên role hệ thống (đúng thiết kế: bảo vệ ở service, đã ghi trong Javadoc và tài liệu). |
| QA-15 | ghi nhận | `edge-probe-output.txt` | `revoke` hai lần: lần hai ghi đè `deletedAt`; `revoke(null)` -> `NullPointerException`. Service nên kiểm `isActive()` trước khi thu hồi. |
| QA-16 | PASS | `edge-probe-output.txt` | Không có setter công khai nào trên `User`, `Role`, `UserRole`, `RolePermission` (quét bằng reflection), đúng "không thêm setter rời". |
| QA-17 | ghi nhận | `tc03-06-10-qa-sql.txt`, `tc01-10-sql.txt` | `ck_users_phone` từ chối: 11 số (thực tế bị `varchar(10)` chặn trước, `22001`), chuỗi rỗng, khoảng trắng đầu, `+912345678`, chữ số Ả Rập-Ấn; riêng khoảng trắng **cuối** (`'0912345678 '`) được Postgres tự cắt về 10 ký tự và nhận (hành vi chuẩn của `varchar`), service nên cắt khoảng trắng. |

QA-01, 02, 07, 11, 13, 14, 15, 17 chỉ ghi nhận hành vi (không có TC/use case yêu cầu ngược lại); không đổi verdict.

## Phát hiện (không chặn, giao PM cân nhắc)

| ID | Mức | Nội dung |
|---|---|---|
| F-01 | Thấp | Link tới `decisions/ShopSphere_Identity_Access_Database_Design_v1.0.md` chết (đã biết, chờ Owner; không tính lỗi). |
| F-02 | Thấp | `recordLoginFailure` đổi bộ đếm trước khi tính `now.plus(lockFor)`; với `Instant`/`Duration` cực đoan phép cộng ném `DateTimeException`/`ArithmeticException` sau khi `failedLoginAttempts` đã tăng. Tài liệu hứa "không đổi trạng thái" chỉ cho tham số sai (đúng); không phủ trường hợp tràn. Có thể tính `now.plus(lockFor)` trước khi tăng bộ đếm. |
| F-03 | Thấp | `changePassword` dùng `String.isBlank()` nên U+00A0 (NBSP) không bị coi là blank và được nhận; U+2003 thì bị chặn. Hash thật không có kiểu này; ghi để service chuẩn hóa. |
| F-04 | Thông tin | `package-info.java` của `identity/domain` và `identity/repository` bằng tiếng Anh (có từ trước ticket này, không phải mã mới); không vi phạm "class/method viết tay mới". |
| F-05 | Thông tin | `ux_roles_code` phân biệt hoa/thường, nên `admin` và `ADMIN` cùng tồn tại được ở DB. Ticket 0025 giữ nguyên V2 nên không phải lỗi; service tạo vai trò nên chuẩn hóa `code` (ví dụ in hoa) để không gây nhầm với vai trò hệ thống. |
| F-06 | Thông tin | Vài assert yếu nhẹ, không làm mất độ tin cậy vì QA kiểm bù bằng SQL/probe: `TC-24` không có assert "có id"; `rejectsMissingFullNameOrPhone` chỉ kiểm kiểu exception; `savesNewRoleAndFindsItByCode` không assert `description`; `TC-18` kiểm "không đổi trạng thái" một lần sau cả chuỗi lệnh gọi. |

## Not verified
- Không có endpoint nên không kiểm HTTP nghiệp vụ ngoài `/actuator/health`.
- Tài liệu `use-case.md` và `api-design-java-api.md` chỉ đọc đối chiếu hành vi/chữ ký, không kiểm từng sơ đồ Mermaid có render được.
- Chưa kiểm tương thích DB dev cũ đã chạy `V2` cũ (checksum Flyway): tài liệu mục 9 đã nói phải xóa DB; QA dùng DB mới hoàn toàn.
- Bảo vệ vai trò hệ thống, chuẩn hóa dữ liệu, ngưỡng khóa: thuộc service ở lát sau, ngoài phạm vi.

## Harness delta
Thông tin cho PM: khi `psql` chạy từ stdin, stdout và stderr xen kẽ làm evidence khó đọc; dùng hàm `pg_temp.try` bắt `constraint_name` rồi `RAISE NOTICE` cho kết quả một dòng/câu. Chưa cần đổi harness.
