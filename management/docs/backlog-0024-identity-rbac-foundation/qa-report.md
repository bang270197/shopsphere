# QA report — ticket 0024 identity: nền dữ liệu RBAC (Phase 4, theo Design v1.0)

**Ticket:** [backlog/0024-identity-rbac-foundation.md](../../backlog/0024-identity-rbac-foundation.md) · **Test cases:** [test-cases.md](test-cases.md) (TC-01..TC-34)
**Verdict:** PASS
**Date:** 2026-12-22 · **Tester:** qa (độc lập, black-box)
**Counts:** 34 passed / 0 failed / 0 blocked (TC-01..TC-34) · QA-NN: 15 case của riêng QA, 0 lỗi, 4 quan sát (mục "Quan sát")

> Lịch sử: báo cáo cũ (7 bảng, 20 TC) đã bị thay hoàn toàn bằng báo cáo này; evidence cũ đã xóa.

## Môi trường
- Postgres 16.16 tạm trong Docker (`postgres:16-alpine`, container `qa-pg-0024b`, cổng host 55434, DB `shopsphere`, user/pass tạm; locale `en_US.utf8`, UTF8). Đã xóa sau khi kiểm.
- Ứng dụng chạy từ `backend/` bằng `sh ./mvnw -B spring-boot:run -Dspring-boot.run.profiles=dev` với `SPRING_DATASOURCE_*` trỏ vào container (cổng 8081). Flyway áp V1 + V2 trên DB trống, Hibernate `ddl-auto=validate` qua, `Started ... in 1.9 s`.
- SQL chạy bằng `psql` qua `docker exec` (script ở scratch, không nằm trong repo). Test Java chạy bằng Maven (Testcontainers Postgres 16-alpine, DB riêng, không dùng chung container trên).
- Không sửa mã sản phẩm, không dùng git. Dọn xong: cổng 8081 và 55434 trống, không còn container/tiến trình do QA bật.
- Evidence (chỉ text) ở [qa-evidence/](qa-evidence/).

## Kết quả theo test case

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | [sql-a](qa-evidence/sql-a-tc01-06.txt) | Đúng 6 bảng `identity.*`; không có `refresh_tokens` (trong DB lẫn tài liệu) |
| TC-02 | PASS | [sql-a](qa-evidence/sql-a-tc01-06.txt) | 6/6 `id` kiểu `uuid`, default `gen_random_uuid()` |
| TC-03 | PASS | [sql-a](qa-evidence/sql-a-tc01-06.txt) | 12 cột đúng thiết kế; 0 cột `full_name/phone/gender/birth_date/active` |
| TC-04 | PASS | [sql-a](qa-evidence/sql-a-tc01-06.txt) | CUSTOMER/STAFF/ADMIN, `is_system=true` cả 3 |
| TC-05 | PASS | [sql-a](qa-evidence/sql-a-tc01-06.txt) | 12 mã đúng danh sách; 12/12 `code = resource\|\|':'\|\|action` |
| TC-06 | PASS | [sql-a](qa-evidence/sql-a-tc01-06.txt) | CUSTOMER 3, STAFF 3, ADMIN 12; tập mã đúng ma trận |
| TC-07 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | `A@X.com` bị `ux_users_email_lower`; `ALICE` bị `ux_users_username_lower` |
| TC-08 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | Sau soft delete, email `a@x.com` và username `alice` dùng lại được |
| TC-09 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | Gán trùng STAFF bị `ux_user_roles_active` |
| TC-10 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | Thu hồi rồi gán lại OK: 2 dòng STAFF (1 revoked, 1 active) |
| TC-11 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | Gán trùng bị `ux_role_permissions_active`; sau revoke gán lại OK (total 2, active 1) |
| TC-12 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | `status='FOO'` -> `ck_users_status`; `failed_login_attempts=-1` -> `ck_users_failed_login_attempts` |
| TC-13 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | `result='MAYBE'` -> `ck_user_security_events_result` |
| TC-14 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | `foo:bar`/`foo,baz` và `foobar`/`foo,bar` đều bị `ck_permissions_code` |
| TC-15 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | `user_roles` user/role không tồn tại bị FK; thêm: `role_permissions` role/permission lạ cũng bị FK |
| TC-16 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | `assigned_by`, `actor_user_id`, `user_id` UUID ngẫu nhiên và null đều được; chỉ có đúng 4 FK trong schema |
| TC-17 | PASS | [sql-b](qa-evidence/sql-b-tc07-17.txt) | Xóa cứng user: 2 sự kiện còn nguyên, `user_id` không đổi |
| TC-18 | PASS | [sql-c](qa-evidence/sql-c-tc18-25-effective-permissions.txt), [mvn-targeted](qa-evidence/mvn-targeted-tests.txt) | SQL tương đương JPQL: ADMIN 12. Test `IdentityRepositoryTest.adminHasAllTwelvePermissions` (khớp: so sánh với toàn bộ `PermissionCode`) |
| TC-19 | PASS | như trên | SQL: CUSTOMER 3, không vai trò 0 hàng. Test `customerHasThreePermissionsAndUserWithoutRolesHasEmptySet` (assert `isNotNull().isEmpty()`) |
| TC-20 | PASS | như trên | SQL: CUSTOMER+STAFF = 5 mã, `product:read` không trùng. Test `unionsPermissionsOfSeveralRoles` |
| TC-21 | PASS | như trên | SQL: revoke `user_roles` STAFF -> 0; khôi phục -> 3. Test `revokedUserRoleContributesNoPermissions` |
| TC-22 | PASS | như trên | 3 trường hợp riêng, SQL: role STAFF xóa mềm -> stf 0 (user có thêm CUSTOMER còn 3); permission `order:update` xóa mềm -> stf còn `order:read, product:read` (admin 11); `role_permissions` (STAFF, order:update) thu hồi -> stf còn 2 (admin vẫn 12). Test `softDeletedRoleContributesNoPermissions` / `softDeletedPermissionIsExcluded` / `revokedRolePermissionIsExcluded` (22a/b/c) |
| TC-23 | PASS | như trên | SQL: user ADMIN xóa mềm -> 0 mã. Test `softDeletedUserHasNoPermissions` (assert `isNotNull().isEmpty()`) |
| TC-24 | PASS | như trên | SQL: `lower(email)=lower('a@X.COM') and deleted_at is null` chỉ trả `Alice`; username `old` đã xóa không thấy. Test `findsOnlyActiveUsersIgnoringCase` (cùng email `A@x.com` ở user xóa và user sống; cả email/username/exists) |
| TC-25 | PASS | như trên | SQL: 3 sự kiện, trang 0 (2 mới nhất), trang 1 (cũ nhất). Test `listsSecurityEventsNewestFirstWithPaging` (assert thứ tự, tổng 3, trang 2 còn 1) |
| TC-26 | PASS | [mvn-clean-verify](qa-evidence/mvn-clean-verify.txt) | `sh ./mvnw -B clean verify`: **61 test, 0 fail, 0 error, 0 skip**, BUILD SUCCESS; `ModuleBoundaryTest` 3/3 xanh. Chia theo lớp: IdentitySchemaTest 19, IdentityRepositoryTest 11, IdentityEnumTest 8, BaseEntityTest 7, ProductionSecretsGuardTest 5, GlobalExceptionHandlerTest 4, ApplicationIntegrationTest 3, ModuleBoundaryTest 3, UserToStringTest 1 (dòng `ERROR ... Unhandled exception` trong log là log mong đợi của `GlobalExceptionHandlerTest`) |
| TC-27 | PASS | [tc27](qa-evidence/tc27-health-flyway.txt) | `GET /actuator/health` = `{"status":"UP"}`; Flyway "Successfully applied 2 migrations ... v2"; Hibernate validate qua |
| TC-28 | PASS | [tc28](qa-evidence/tc28-config.txt), [sql-d](qa-evidence/sql-d-tc28-29-32-33.txt) | `hibernate.jdbc.time_zone: UTC` trong `application.yml`; 0 cột `*_at`/`locked_until` không phải `timestamptz`. Test `IdentitySchemaTest.timeZoneIsUtcAndAllTimeColumnsAreTimestamptz` |
| TC-29 | PASS | [cột](qa-evidence/tc29-doc-vs-db-columns.txt), [tên](qa-evidence/tc29-doc-vs-db-names.txt), [misc](qa-evidence/tc29-doc-misc.txt), [sql-d](qa-evidence/sql-d-tc28-29-32-33.txt) | Đối chiếu tự động 51/51 cột (kiểu, null, default) tài liệu = `information_schema`, 0 lệch; 16/16 tên index và check constraint tài liệu = `pg_indexes`/`pg_constraint`; điều kiện `WHERE deleted_at IS NULL`, cột index, 4 FK khớp. Có 1 ER Mermaid đủ 6 bảng; ma trận vai trò x quyền (3/3/12); 10 loại sự kiện khớp Design v1.0; không còn nhắc `refresh_tokens` |
| TC-30 | PASS | [tc30](qa-evidence/tc30-javadoc.txt) | 28 file trong `identity/` và `common/persistence/`: mọi class, enum, enum constant, constructor, method viết tay có Javadoc tiếng Việt; getter/setter do Lombok sinh, field có Javadoc. 2 hit của quét tự động là false positive đã kiểm tay. Xem quan sát 1 về `package-info.java` |
| TC-31 | PASS | [mvn-targeted](qa-evidence/mvn-targeted-tests.txt) | `UserToStringTest.userToStringNeverContainsPasswordHash`: có `alice`, email, không chứa hash. Mã: `@ToString(onlyExplicitlyIncluded = true)` chỉ include id/username/email/status |
| TC-32 | PASS | [sql-d](qa-evidence/sql-d-tc28-29-32-33.txt), [mvn-targeted](qa-evidence/mvn-targeted-tests.txt) | SQL đọc cột: `DISABLED`, `LOGIN_FAILED`, `FAILURE` (chuỗi). Test `IdentityEnumTest.enumsArePersistedAsStrings` lưu qua JPA rồi đọc cột bằng `jdbc` -> đúng chuỗi |
| TC-33 | PASS | [sql-d](qa-evidence/sql-d-tc28-29-32-33.txt), [mvn-targeted](qa-evidence/mvn-targeted-tests.txt) | SQL: 12 mã `PermissionCode` mỗi mã 1 dòng, 0 dòng thừa; 3 vai trò mỗi mã 1 dòng; `ACTIVE/LOCKED/DISABLED` và `SUCCESS/FAILURE` được nhận; `active`, `0`, `DELETED`, `success`, `1` bị từ chối. Test: `everyPermissionCodeHasExactlyOneSeedRow`, `everySystemRoleHasExactlyOneSeedRow`, `checkConstraintsAllowExactlyTheEnumValues` (so tập giá trị của constraint với enum), `databaseAcceptsEveryStatusAndResultValue` |
| TC-34 | PASS | [tc30](qa-evidence/tc30-javadoc.txt), [mvn-targeted](qa-evidence/mvn-targeted-tests.txt) | `PermissionCode`/`SystemRole` có Javadoc tiếng Việt (cả enum constant). Test `permissionCodeIsStableResourceColonAction` (12 mã, `getCode() = resource:action`, khác `name()`), `systemRoleCodesAreStable` |

Ánh xạ test Java chạy lại (`sh ./mvnw -B test -Dtest=IdentityRepositoryTest,IdentityEnumTest,UserToStringTest,BaseEntityTest`: 27 test, 0 lỗi): TC-18..25 <- `IdentityRepositoryTest` (11 test, kể cả `lookupsIgnoreSoftDeletedRows` cho các truy vấn tra cứu phụ); TC-31 <- `UserToStringTest`; TC-32..34 <- `IdentityEnumTest` (8, kể cả `securityEventTypeHasTheTenDesignValues` = 10 loại sự kiện); `BaseEntityTest` (7) kiểm lớp base và `everyEntityMapsExactlyTheColumnsOfItsTable` hỗ trợ TC-03/TC-29. `IdentitySchemaTest` (19) chạy trong `verify`, tự gắn nhãn TC-01..17 và TC-28 cho đúng các test mà QA đã tái hiện bằng SQL ở trên. Mọi test đọc được khớp đúng ý TC tương ứng; các test dùng assert chặt (`hasSize`, `isEqualTo` tập đầy đủ, `containsExactly...`), không có assert rỗng.

## Case của QA (QA-NN, tách khỏi case của BA)

| ID | Status | Evidence | Kết quả quan sát |
|---|---|---|---|
| QA-01 | PASS | [sql-e](qa-evidence/sql-e-qa-extra.txt) | `lower()` chữ có dấu (locale `en_US.utf8`): `ÁNH` rồi `ánh` bị chặn (trùng `ánh`); `ANH` (không dấu) là user khác, đúng (không gộp dấu) |
| QA-02 | PASS | như trên | Hai user cùng email đều đã xóa mềm cùng tồn tại; tạo user mới `DUP@x.com` OK; thêm user thứ hai cùng email bị chặn |
| QA-03 | PASS | như trên | `assigned_by` = chính `user_id`: DB chấp nhận (không FK, không check). Chặn tự gán là việc của service |
| QA-04 | PASS | như trên | Xóa cứng user còn `user_roles`: bị FK `user_roles_user_id_fkey`; xóa cứng role/permission còn mapping: bị FK `role_permissions_*_fkey` |
| QA-05 | PASS | như trên | `metadata='not json'`: lỗi `invalid input syntax for type json`; `NULL`: vi phạm NOT NULL; `[1,2]` (mảng) và object được chấp nhận |
| QA-06 | PASS | như trên | `event_type`: 50 ký tự OK, 51 bị `value too long`, `NULL` bị chặn; chuỗi rỗng `''` và mã lạ được chấp nhận (không check, theo thiết kế) |
| QA-07 | PASS | như trên | DB chỉ ghi nhận: `LOCKED` + `locked_until` quá khứ, `LOCKED` + null, `ACTIVE` + `locked_until` tương lai đều được chấp nhận (không ràng buộc chéo `status`/`locked_until`) |
| QA-08 | PASS | như trên | Giới hạn độ dài: username 101, email 255+, password_hash 256, ip 46, user_agent 501 bị chặn; IPv6 đầy đủ (39 ký tự) và user_agent 500 OK |
| QA-09 | PASS | như trên | Quan sát: username `''` và email có khoảng trắng cuối `'l1@x.com '` được chấp nhận (không check độ dài tối thiểu/trim); validation thuộc tầng service |
| QA-10 | PASS | như trên | NOT NULL: thiếu `password_hash` hoặc `username` bị chặn |
| QA-11 | PASS | như trên | `permissions.code`: `Order:Read` và `order:read` cùng tồn tại (unique phân biệt hoa/thường); chỉ chặn trùng đúng chuỗi |
| QA-12 | PASS | như trên | `roles.code`: `admin` và `ADMIN` cùng tồn tại; chỉ chặn trùng đúng chuỗi |
| QA-13 | PASS | như trên | `updated_at` không tự đổi khi UPDATE bằng SQL thuần (không trigger); do JPA `AuditableEntity` cập nhật (đã có test ở `BaseEntityTest`) |
| QA-14 | PASS | sql-c (TC-22a) | Role xóa mềm khi còn mapping hiệu lực: DB cho phép, quyền hiệu lực loại đúng |
| QA-15 | PASS | sql-e | `user_roles` trỏ tới user đã xóa mềm: DB chấp nhận; quyền hiệu lực vẫn rỗng nhờ lọc `u.deleted_at is null` (TC-23) |

## Quan sát (không đổi verdict, không phải lỗi)
1. **`package-info.java` bằng tiếng Anh** (6 file của `identity/*`, tạo từ 2026-12-21, trước ticket này). ADR 0006 yêu cầu Javadoc tiếng Việt cho class/method; package-info không thuộc "class và method viết tay mới" của TC-30 nên không tính, nhưng nên Việt hóa khi tiện.
2. **Case-sensitivity không đối xứng:** `users.email/username` không phân biệt hoa/thường (QA-01), nhưng `roles.code` và `permissions.code` phân biệt (QA-11, QA-12). Đúng theo migration/thiết kế (chỉ `users` dùng `lower()`); service nên chuẩn hóa mã khi tạo vai trò/quyền động.
3. **DB không chặn** `username` rỗng, email có khoảng trắng, `assigned_by` = user, `LOCKED` không kèm `locked_until`, `event_type` rỗng/lạ. Cố ý theo thiết kế; bắt buộc có validation ở service ở các lát sau.
4. **Chưa lọc `users.status`** trong quyền hiệu lực (user `DISABLED/LOCKED` vẫn có tập quyền). Tài liệu đã ghi rõ thuộc lát đăng nhập.

## Contradictions giữa test case và use case
Không phát hiện.

## Not verified
- Endpoint, JWT, băm mật khẩu (ngoài phạm vi ticket; chỉ có `GET /actuator/health`, đã kiểm).
- Mutation testing: không sửa mã sản phẩm nên không kiểm được việc test Java có bắt được lỗi khi câu truy vấn bị bỏ một điều kiện `deleted_at`; thay vào đó QA tự dựng lại từng điều kiện lọc trong SQL tương đương JPQL (TC-21..23) và đã đọc mã assert.
- Câu JPQL được đối chiếu bằng SQL tương đương viết tay (đọc từ `PermissionRepository`), không chạy JPQL trực tiếp ngoài test tự động.
- Hiệu năng, concurrency (hai request gán cùng role cùng lúc) chưa kiểm; unique index là cơ chế bảo vệ cuối.
- Mô tả cột/ngữ nghĩa văn bản của tài liệu (ví dụ, diễn giải) chỉ rà bằng mắt, chỉ phần cấu trúc (cột/kiểu/null/default/tên index/constraint) được đối chiếu tự động.
- Chạy trên Postgres 16 duy nhất; các phiên bản khác chưa thử.

## Counts
34 passed / 0 failed / 0 blocked (TC-01..TC-34) · QA-01..QA-15 đều ghi nhận hành vi như mong đợi.
