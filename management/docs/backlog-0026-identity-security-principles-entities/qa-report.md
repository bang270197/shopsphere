# QA report — Backlog 0026: Identity, nguyên tắc bảo mật trong entity

**Ticket:** [backlog/0026-identity-security-principles-entities.md](../../backlog/0026-identity-security-principles-entities.md) · **Test cases:** [test-cases.md](test-cases.md) (24 TC) · **ADR:** [0013](../../decisions/0013-identity-security-principles.md)
**Verdict:** PASS
**Date:** 2026-12-22 · **Verifier:** qa (độc lập, black-box)
**Counts:** 24 passed / 0 failed / 0 blocked (TC); các hàng QA-01..QA-15 (gộp QA-12, QA-13 vào QA-01, QA-05): 0 failed; 6 quan sát Low/Info ở mục "Quan sát"

## Môi trường và cách chạy
- Postgres 16.16 tạm: `docker run -d --name qa-pg-0026 -e POSTGRES_DB=shopsphere -p 55436:5432 postgres:16` (user/pass tạm, không ghi vào evidence).
- Ứng dụng: `sh ./mvnw spring-boot:run` từ `backend/`, profile dev, `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` trỏ vào container, JDK 21.0.13.1, cổng 8081. Flyway áp V1, V2, V3 (`Successfully validated 3 migrations`), Hibernate `ddl-auto: validate` qua, `Started ShopSphereApplication in 2.3s`, `/actuator/health` = `{"status":"UP"}` ([app-start.log](qa-evidence/app-start.log)).
- SQL: `docker exec -i qa-pg-0026 psql ...`. Test tự động: Maven + Testcontainers `postgres:16-alpine`.
- Không sửa mã sản phẩm, không chạy git ghi (chỉ `git show HEAD:...` đọc V2). Mutation và test QA bổ sung chạy trên **bản sao trong scratch**, đã xóa sau khi xong; `diff -r` xác nhận bản sao khôi phục giống bản gốc trước khi chạy test QA.
- Dọn dẹp: container `qa-pg-0026` đã xóa, tiến trình ứng dụng đã dừng, cổng 8081 và 55436 trống (`lsof` rỗng).

## Kết quả theo TC

| ID | Pri | Status | Evidence | Ghi chú |
|---|---|---|---|---|
| TC-01 | P0 | PASS | [tc01-02-04-06-schema.txt](qa-evidence/tc01-02-04-06-schema.txt) | `information_schema.tables` schema `identity` trả đúng 7 bảng; `flyway_schema_history` có rank 1/2/3, version 1/2/3, `success = t`. SHA-256 của V2 ở `HEAD` (`git show`) = working tree = `834447c7...2d45` (V2 không đổi); Flyway validate 3 migration không báo checksum lệch |
| TC-02 | P0 | PASS | như trên | Đúng 10 cột; kiểu, độ dài (64/45/500), NOT NULL, `gen_random_uuid()`, `now()` đúng đặc tả |
| TC-03 | P0 | PASS | [tc03-05-qa-sql-constraints.txt](qa-evidence/tc03-05-qa-sql-constraints.txt) | Trùng hash: `violates unique constraint "ux_refresh_tokens_token_hash"`. 65 ký tự: `value too long for type character varying(64)` (Postgres không có tên constraint cho lỗi độ dài, đúng kỳ vọng) |
| TC-04 | P0 | PASS | schema + constraints txt | `user_id` lạ: `violates foreign key constraint "refresh_tokens_user_id_fkey"`. `pg_constraint` liệt kê đúng 5 FK (4 cũ + `refresh_tokens_user_id_fkey`). `replaced_by` trỏ uuid không tồn tại chèn được (không FK), không có FK nào trên cột này |
| TC-05 | P1 | PASS | constraints txt | `expires_at = created_at`, `<`, và `= now()` cùng câu lệnh đều bị `ck_refresh_tokens_expiry`; chênh 1 micro-giây chèn được (biên đúng là `>` ngặt) |
| TC-06 | P1 | PASS | schema txt | `ix_refresh_tokens_user_id`, `ix_refresh_tokens_family_id` (btree) có mặt, cùng `ux_refresh_tokens_token_hash` và pkey |
| TC-07 | P0 | PASS | [tc07-old-schema-unchanged.txt](qa-evidence/tc07-old-schema-unchanged.txt) | 6 bảng cũ giữ số cột (users 16, roles 9, permissions 9, user_roles 6, role_permissions 5, events 10); 3 vai trò, 12 quyền, ma trận ADMIN 12 / CUSTOMER 3 / STAFF 3 (tổng 18); 6 partial unique cũ; 4 FK cũ nguyên; V2 checksum không đổi |
| TC-08 | P0 | PASS | [tc08-22-mvn-test.log](qa-evidence/tc08-22-mvn-test.log) | `IdentityEnumTest.securityEventTypeHasTwentyTwoValues` (`hasSize(22).containsExactlyInAnyOrder` đủ 22 tên) và `everyEventTypeIsPersistedByName` (lưu từng giá trị rồi đọc cột bằng `JdbcTemplate`, so với `type.name()`). Assert đủ chặt. Javadoc: 22 hằng số đều có `/** */` tiếng Việt |
| TC-09 | P0 | PASS | như trên | `AdminGuardFlagsTest.onlyRoleAndPermissionManageAreAdminOnly`: lọc `isAdminOnly()` trên 12 mã, `containsExactlyInAnyOrder(ROLE_MANAGE, PERMISSION_MANAGE)`, `values()` có 12 |
| TC-10 | P1 | PASS | như trên | `isSystemAdminOnlyForExactAdminCode`: ADMIN true; STAFF, `admin`, SUPPORT false. Cài đặt dùng `SystemRole.ADMIN.matches(code)` |
| TC-11 | P0 | PASS | như trên | `RefreshTokenBehaviorTest.constructorSetsFieldsAndStartsActive` + `constructorRejectsNullRequiredArguments` (4 tham số null, mỗi cái ném NPE; ip/ua null được). Phần DB: `RefreshTokenRepositoryTest.persistingSetsIdAndCreatedAt` (id, createdAt khác null, revokedAt null) |
| TC-12 | P0 | PASS | như trên | `isUsableOnlyBeforeExpiryAndWhenNotRevoked`: trước T true; đúng T false; sau T false; đã revoke false. Có thêm `isUsableRejectsNullNow`. Mutation M3 (đổi `isAfter` thành `!isBefore`) làm test này FAIL, nên biên được test bắt thật |
| TC-13 | P0 | PASS | như trên | `revokeKeepsFirstTimestamp`: `revoke(t1)`, `revoke(t2)` giữ t1, `isUsable` false. Mutation M4 (bỏ guard idempotent) làm 2 test FAIL |
| TC-14 | P0 | PASS | như trên | `rotateRevokesAndRecordsReplacement`: revokedAt = now, replacedBy = newId, `isReplaced`, revoke sau không đổi mốc, `rotate(null, ...)` và `rotate(id, null)` NPE |
| TC-15 | P0 | PASS | như trên | `toStringHidesSensitiveFields` kiểm hash, IP, `Mozilla` không xuất hiện. Mutation M6 (thêm `@ToString.Include` vào `tokenHash`) làm test FAIL. Mã nguồn: `@ToString(onlyExplicitlyIncluded = true)`, chỉ `userId, familyId, expiresAt, revokedAt, replacedBy` (+ id, createdAt từ super) |
| TC-16 | P0 | PASS | như trên | `findsByTokenHash`: tìm thấy đúng id (sau `em.clear()`), hash `"x"` rỗng |
| TC-17 | P1 | PASS | như trên | `findsAllByFamilyId`: đúng 2 token F1, không lẫn F2 |
| TC-18 | P0 | PASS | như trên + [tc-risk-c-modifying-sql.txt](qa-evidence/tc-risk-c-modifying-sql.txt) | Test: trả 2, token đã thu hồi giữ mốc `2026-12-01`, user B không đổi (revokedAt null), gọi lần 2 trả 0; đọc lại bằng native nên không bị L1 cache che. Mutation M5 làm test FAIL |
| TC-19 | P0 | PASS | như trên | `revokeFamilyOnlyTouchesActiveTokensOfThatFamily`: trả 1 (token đã thay thế giữ mốc `2026-12-10`), mọi token F1 có revokedAt, F2 null |
| TC-20 | P0 | PASS | như trên | `SoftDeleteRestrictionTest` 6 test, cả 5 entity: `findById` rỗng, `existsById` false, `count` = số hiện hành, `findAll` chỉ hiện hành, cả JPQL không lọc; `em.flush()` + `em.clear()` trước khi đọc; đối chiếu đếm native để chứng minh bản ghi còn trong DB. Mutation M1 (bỏ `@SQLRestriction` khỏi `User`) làm `hidesSoftDeletedUsers` FAIL ở `findById` |
| TC-21 | P0 | PASS | như trên | `IdentityRepositoryTest` 13 test xanh gồm TC-18..24 (0024): ADMIN 12 mã, CUSTOMER 3, hợp 5, thu hồi user_role, xóa mềm role, permission, role_permission, user. Xem quan sát O-1 về việc test này không phân biệt lọc tường minh |
| TC-22 | P1 | PASS | như trên | `revokedUserRoleStillExistsPhysicallyForNativeHistory`: native `count(*) ... deleted_at is not null` = 1, `userRoles.findById` rỗng; có comment lý do native |
| TC-23 | P0 | PASS | [tc23-mvn-clean-verify.log](qa-evidence/tc23-mvn-clean-verify.log), [health](qa-evidence/tc23-health-after-verify.txt) | `sh ./mvnw -B clean verify`: **Tests run: 119, Failures: 0, Errors: 0, Skipped: 0, BUILD SUCCESS** (≥ 94 + test mới). `ModuleBoundaryTest` 3 test xanh, `ApplicationIntegrationTest` 3 xanh. `/actuator/health` UP trước và sau build (khởi động lại: `Schema "public" is up to date`). Javadoc: rà `identity/domain`, `identity/repository`, `common/persistence`: mọi class, method, hằng enum viết tay mới đều có Javadoc tiếng Việt (heuristic chỉ bắt các dòng gọi `revoke(now)`, `markDeleted(at)`, `super(...)` và `throw`, không phải khai báo) |
| TC-24 | P1 | PASS | [tc24-doc-vs-db-columns.txt](qa-evidence/tc24-doc-vs-db-columns.txt) | Script so cột bảng 3.1..3.7 của tài liệu với `information_schema`: 7 bảng, 0 sai kiểu/null (roles, permissions gộp `created_at, updated_at` một dòng, khớp). Mọi chỉ mục (15 không tính pkey) và check constraint có tên trong tài liệu; 5 FK ghi ở mục 2. ER có 7 bảng (`refresh_tokens` có entity riêng, quan hệ `users ||--o{ refresh_tokens`). Có mục 3.7 `refresh_tokens`, mục 2.1 `@SQLRestriction`, mục 5 (22 giá trị, khớp enum), mục 7 `isAdminOnly`, mục 10A chiến lược JWT, ghi lệch Design v1.0 và trỏ ADR 0013 |

## Kiểm tra điểm rủi ro nêu trong brief

| Điểm | Kết quả | Chứng cứ |
|---|---|---|
| (a) `@SQLRestriction` đúng 5 entity, không có trên `RefreshToken`/`SecurityEvent` | OK | `grep SQLRestriction` trong `src/main`: `User`, `UserRole`, `Permission`, `RolePermission`, `Role` (mỗi cái 1 annotation); `RefreshToken` chỉ nhắc trong Javadoc; `SecurityEvent` không có |
| (b) Truy vấn quyền hiệu lực lọc tường minh ở 5 chỗ | OK | `PermissionRepository.findEffectiveCodesByUserId`: `u.deletedAt`, `ur.deletedAt`, `r.deletedAt`, `rp.deletedAt`, `p.deletedAt is null`. Lưu ý O-1 |
| (c) Hai `@Modifying` chỉ đụng token chưa thu hồi, không đụng user/chuỗi khác | OK | SQL tương đương trên Postgres thật: user A có 3 token chưa thu hồi → `UPDATE 3`, token đã thu hồi giữ mốc cũ, user B nguyên; family → `UPDATE 2`, lần gọi lại `UPDATE 0`. JPQL trong mã đúng như SQL này (`revoked_at is null`); mutation M5 chứng minh test bắt lỗi |
| (d) `toString` không lộ hash/IP/UA | OK | TC-15 + M6 |
| (e) `isUsable` đúng biên | OK | TC-12 + M3 |

Mutation (bản sao scratch, [mutation-checks-output.txt](qa-evidence/mutation-checks-output.txt)): M1, M3, M4, M5, M6 đều bị test bắt (FAIL đúng chỗ). M2 sống sót, xem O-1.

## Case QA bổ sung

Chạy bằng SQL ([tc03-05-qa-sql-constraints.txt](qa-evidence/tc03-05-qa-sql-constraints.txt)) và một lớp test scratch ([QaExtraTest.java.txt](qa-evidence/QaExtraTest.java.txt), output [qa-extra-output.txt](qa-evidence/qa-extra-output.txt), 9 test xanh).

| ID | Status | Quan sát |
|---|---|---|
| QA-01 | PASS | `token_hash` phân biệt hoa/thường: `'a'*64`, `'A'*64`, `'a'*63+'A'` là 3 dòng khác nhau; hash trùng đúng từng ký tự bị `ux_` từ chối. JPA `findByTokenHash` cũng case-sensitive (QA-12). Service phải luôn chuẩn hóa một dạng hex |
| QA-02 | PASS (ghi nhận) | Hash 64 ký tự không phải hex (`zzz...`) và chuỗi rỗng `''` đều chèn được: DB chỉ ràng buộc độ dài tối đa, không check định dạng. Đúng đặc tả ADR 0013 (không yêu cầu), nhắc service băm SHA-256 hex chuẩn (O-4) |
| QA-03 | PASS (ghi nhận) | `expires_at = 'infinity'` và `9999-12-31` chèn được; `-infinity` bị check. Không có giới hạn trên (O-5) |
| QA-04 | PASS (ghi nhận) | Cùng `family_id` cho hai user chèn được (không ràng buộc); `revokeFamily(F)` khi đó thu hồi token của cả hai user (`UPDATE 2` gồm user B) (O-3) |
| QA-05 | PASS | Xóa cứng user còn refresh token: bị FK chặn (`refresh_tokens_user_id_fkey`), cả qua SQL lẫn `users.delete()` + flush (`DataIntegrityViolationException`, QA-13) |
| QA-06 | PASS | Xóa mềm user không đụng token (token vẫn còn); việc thu hồi là trách nhiệm service (ADR 0013), ngoài phạm vi ticket |
| QA-07 | PASS (ghi nhận) | `markDeleted` chưa flush: `findById` vẫn thấy (đúng). Đã flush nhưng chưa `clear()`: `findById` **vẫn trả bản ghi** (lấy từ persistence context L1, không chạm SQL) trong khi `existsById` = false và JPQL count = 0. Sau `clear()` mới ẩn (O-2) |
| QA-08 | PASS | Xóa mềm role seed `STAFF`: `findAll` = [ADMIN, CUSTOMER], `count` = 2; tạo lại role `STAFF` mới được (partial unique), `findAll` = 3 |
| QA-09 | PASS (ghi nhận) | `rotate(a, t0)` rồi `rotate(b, t1)`: `revokedAt` giữ `t0` nhưng `replacedBy` bị ghi đè thành `b` (O-6) |
| QA-10 | PASS | Hash 65 ký tự qua JPA bị từ chối |
| QA-11 | PASS | Token có `expiresAt` trong quá khứ qua JPA bị `ck_refresh_tokens_expiry` (app đặt `created_at` = `Instant.now()`) |
| QA-14 | PASS | Token đã thu hồi vẫn tìm được bằng `findById`/`findByTokenHash` (không có `@SQLRestriction`); `revokeAllActiveByUserId` gọi lặp trả 0; `revokeFamily` với chuỗi không tồn tại trả 0 |
| QA-15 | PASS | `SecurityEvent` không có `@SQLRestriction` (đọc mã; bảng chỉ ghi thêm, không `deleted_at`). Biên cột `ip_address` 45 ok / 46 từ chối, `user_agent` 500 ok / 501 từ chối (SQL) |

## Quan sát (không đổi verdict, không phải FAIL)

- **O-1 (Info, TC-21).** Do `@SQLRestriction` áp lên mọi entity trong JPQL join, các điều kiện `deletedAt is null` tường minh trong `findEffectiveCodesByUserId` trở nên thừa với test hiện tại: mutation M2 (xóa cả 5 lọc tường minh) vẫn xanh `IdentityRepositoryTest`. Hai lớp bảo vệ đúng như ADR 0013, nhưng không test nào chứng minh lớp tường minh riêng lẻ. Chấp nhận được; nếu muốn chứng minh phòng thủ chiều sâu cần test không phụ thuộc annotation (ví dụ native).
- **O-2 (Low, tài liệu).** `02-identity-data-model.md` mục 2.1 viết "bản ghi đã xóa không bao giờ lọt ra". Thực tế `findById` trong cùng persistence context vẫn trả entity đã `markDeleted` (QA-07). Tài liệu đã có chú thích "sau `clear()`", nhưng nên nói rõ cho service: sau `markDeleted` không dựa vào `findById` cùng transaction để kiểm tra "đã xóa".
- **O-3 (Low, thiết kế).** `family_id` không gắn với `user_id` ở DB và `revokeFamily(familyId, now)` không lọc theo user. Chỉ an toàn khi service sinh `family_id` bằng UUID ngẫu nhiên mới cho mỗi lần đăng nhập. Lát login cần giữ bất biến này.
- **O-4 (Low).** DB và entity không kiểm định dạng `token_hash` (hex 64); chuỗi rỗng và ký tự lạ hợp lệ. Trách nhiệm của service băm.
- **O-5 (Low).** `expires_at` không có giới hạn trên, `infinity` hợp lệ; TTL do service cấu hình.
- **O-6 (Low).** `rotate` gọi lần hai ghi đè `replacedBy` dù `revokedAt` giữ nguyên; TC-14 không yêu cầu idempotent cho `replacedBy`. Nếu muốn lưu vết chuỗi thay thế đầu tiên cần bảo vệ thêm ở service/entity.

## Not verified
- Endpoint, ký/đọc JWT, `PasswordEncoder`, băm SHA-256 thật, quy tắc service (kiểm actor, ADMIN cuối cùng, thu hồi hàng loạt khi đổi quyền role, khóa advisory): ngoài phạm vi ticket (chưa có).
- Hành vi dưới tải/đồng thời (hai request cùng dùng một refresh token): không kiểm, thuộc lát service.
- Không chạy lại trên Postgres khác phiên bản 16.

## Evidence
Thư mục [qa-evidence/](qa-evidence/): `tc01-02-04-06-schema.txt`, `tc03-05-qa-sql-constraints.txt`, `tc07-old-schema-unchanged.txt`, `tc-risk-c-modifying-sql.txt`, `tc08-22-mvn-test.log` (104 test), `tc23-mvn-clean-verify.log` (119 test), `tc23-health-*.txt`, `tc24-doc-vs-db-columns.txt`, `mutation-checks-output.txt`, `QaExtraTest.java.txt`, `qa-extra-output.txt`, `app-start.log`, `app-restart.log`. Không có token, cookie hay thông tin đăng nhập thật; mật khẩu DB tạm không ghi vào file.
