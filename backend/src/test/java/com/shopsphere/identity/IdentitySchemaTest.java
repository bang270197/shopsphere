package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm tra schema {@code identity} do migration V2 dựng ra, chạy trên Postgres thật: bảng, cột, dữ liệu seed và các
 * ràng buộc mà DB phải tự bảo vệ (không chỉ dựa vào validation ở tầng Java).
 * <p>
 * Ánh xạ test case (TC) của {@code test-cases.md}: TC-01..TC-17 và TC-28 kiểm ở đây bằng SQL qua {@link JdbcTemplate}.
 */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class IdentitySchemaTest {

    private static final List<String> SEVEN_TABLES = List.of(
            "users", "roles", "user_roles", "permissions", "role_permissions", "user_security_events",
            "refresh_tokens");

    /** Checksum Flyway của V1, V2, V3 tại thời điểm đã commit và push (đo từ Postgres thật). */
    private static final int V1_CHECKSUM = -2001703358;
    private static final int V2_CHECKSUM = 1225207720;
    private static final int V3_CHECKSUM = 1765517362;
    /** Checksum của V4 (ticket 0027), đo từ Flyway; V5 (ticket 0042) không được phép làm đổi nó. */
    private static final int V4_CHECKSUM = 1891298917;

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Environment environment;

    /**
     * Dọn dữ liệu do test tạo để các test độc lập với nhau, nhưng giữ nguyên dữ liệu seed:
     * vai trò hệ thống, 14 quyền và ma trận gán (vai trò/quyền do test tạo là không phải hệ thống hoặc có resource {@code tc}).
     */
    @AfterEach
    void cleanUp() {
        jdbc.update("delete from identity.refresh_tokens");
        jdbc.update("delete from identity.user_security_events");
        jdbc.update("delete from identity.user_roles");
        jdbc.update("delete from identity.users");
        jdbc.update("delete from identity.role_permissions where role_id in "
                + "(select id from identity.roles where is_system = false) "
                + "or permission_id in (select id from identity.permissions where resource = 'tc')");
        jdbc.update("delete from identity.roles where is_system = false");
        jdbc.update("delete from identity.permissions where resource = 'tc'");
    }

    /** Chèn một người dùng hợp lệ và trả về id. */
    private UUID insertUser(String username, String email) {
        return jdbc.queryForObject(
                "insert into identity.users (username, email, password_hash, full_name, phone) "
                        + "values (?, ?, 'x', 'A', '0912345678') returning id",
                UUID.class, username, email);
    }

    /** Lấy id vai trò hiện hành theo mã. */
    private UUID roleId(String code) {
        return jdbc.queryForObject(
                "select id from identity.roles where code = ? and deleted_at is null", UUID.class, code);
    }

    /** Lấy id quyền hiện hành theo mã. */
    private UUID permissionId(String code) {
        return jdbc.queryForObject(
                "select id from identity.permissions where code = ? and deleted_at is null", UUID.class, code);
    }

    /** Gán vai trò cho người dùng và trả về id dòng user_roles. */
    private UUID assignRole(UUID userId, UUID roleId) {
        return jdbc.queryForObject(
                "insert into identity.user_roles (user_id, role_id) values (?, ?) returning id",
                UUID.class, userId, roleId);
    }

    /** Mã quyền hiệu lực (chưa thu hồi) của một vai trò hệ thống, sắp xếp theo mã. */
    private List<String> permissionsOf(String roleCode) {
        return jdbc.queryForList(
                "select p.code from identity.role_permissions rp "
                        + "join identity.roles r on r.id = rp.role_id "
                        + "join identity.permissions p on p.id = rp.permission_id "
                        + "where r.code = ? and rp.deleted_at is null order by p.code",
                String.class, roleCode);
    }

    /** TC-01 (0026, 0027): đúng 7 bảng (6 bảng cũ và refresh_tokens); Flyway đã áp V1 đến V8 thành công. */
    @Test
    void createsExactlySevenTablesAndFlywayAppliedV1ToV8() {
        List<String> tables = jdbc.queryForList(
                "select table_name from information_schema.tables "
                        + "where table_schema = 'identity' and table_type = 'BASE TABLE' "
                        + "and table_name <> 'flyway_schema_history'",
                String.class);
        assertThat(tables).containsExactlyInAnyOrderElementsOf(SEVEN_TABLES);
        List<String> versions = jdbc.queryForList(
                "select version from flyway_schema_history where success order by installed_rank", String.class);
        assertThat(versions).containsExactly("1", "2", "3", "4", "5", "6", "7", "8");
    }

    /** TC-02: cột id của cả 7 bảng đều là uuid. */
    @Test
    void everyTableHasUuidPrimaryKey() {
        List<String> uuidIdTables = jdbc.queryForList(
                "select table_name from information_schema.columns "
                        + "where table_schema = 'identity' and column_name = 'id' and data_type = 'uuid'",
                String.class);
        assertThat(uuidIdTables).containsExactlyInAnyOrderElementsOf(SEVEN_TABLES);
    }

    /** TC-01 (0025): users có đúng 16 cột; full_name, phone NOT NULL; gender, birth_date cho phép null. */
    @Test
    void usersHasSixteenColumnsWithProfile() {
        List<String> columns = jdbc.queryForList(
                "select column_name from information_schema.columns "
                        + "where table_schema = 'identity' and table_name = 'users'",
                String.class);
        assertThat(columns).containsExactlyInAnyOrder(
                "id", "username", "email", "password_hash", "full_name", "phone", "gender", "birth_date", "status",
                "failed_login_attempts", "locked_until", "password_changed_at", "last_login_at", "created_at",
                "updated_at", "deleted_at");
        assertThat(columns).hasSize(16).doesNotContain("active");
        assertThat(nullable("full_name")).isEqualTo("NO");
        assertThat(nullable("phone")).isEqualTo("NO");
        assertThat(nullable("gender")).isEqualTo("YES");
        assertThat(nullable("birth_date")).isEqualTo("YES");
    }

    /** Cho biết một cột của users có cho phép null không (YES/NO). */
    private String nullable(String column) {
        return jdbc.queryForObject("select is_nullable from information_schema.columns "
                + "where table_schema = 'identity' and table_name = 'users' and column_name = ?", String.class, column);
    }

    /** Chèn một user với phone/gender/birth_date cho trước (null được phép với hai cột sau). */
    private void insertProfile(String username, String phone, String gender, String birthDate) {
        jdbc.update("insert into identity.users (username, email, password_hash, full_name, phone, gender, birth_date) "
                + "values (?, ?, 'x', 'A', ?, ?, ?::date)", username, username + "@x.com", phone, gender, birthDate);
    }

    /** TC-02 (0025): hồ sơ hợp lệ được chèn và đọc lại đúng. */
    @Test
    void acceptsValidProfile() {
        insertProfile("alice", "0912345678", "FEMALE", "1990-05-20");

        assertThat(jdbc.queryForMap("select phone, gender, birth_date::text as bd from identity.users"))
                .containsEntry("phone", "0912345678").containsEntry("gender", "FEMALE")
                .containsEntry("bd", "1990-05-20");
    }

    /** TC-03 (0025): phone sai định dạng bị ck_users_phone từ chối. */
    @Test
    void rejectsMalformedPhone() {
        for (String bad : List.of("091234567", "1912345678", "09123456a8", "0912-45678")) {
            assertThatThrownBy(() -> insertProfile("u" + bad, bad, null, null))
                    .as(bad).isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_users_phone");
        }
    }

    /** TC-04 (0025): gender ngoài MALE/FEMALE/OTHER bị ck_users_gender từ chối; null được phép. */
    @Test
    void rejectsUnknownGender() {
        assertThatThrownBy(() -> insertProfile("x1", "0912345678", "X", null))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_users_gender");
        insertProfile("x2", "0912345678", null, null);
    }

    /** TC-05 (0025): phone không unique. */
    @Test
    void allowsSamePhoneForDifferentUsers() {
        insertProfile("p1", "0912345678", null, null);
        insertProfile("p2", "0912345678", null, null);

        assertThat(jdbc.queryForObject("select count(*) from identity.users where phone = '0912345678'",
                Integer.class)).isEqualTo(2);
    }

    /** TC-06 (0025): thiếu full_name hoặc phone bị từ chối (NOT NULL). */
    @Test
    void rejectsMissingFullNameOrPhone() {
        assertThatThrownBy(() -> jdbc.update(
                "insert into identity.users (username, email, password_hash, phone) values ('n1', 'n1@x.com', 'x', '0912345678')"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                "insert into identity.users (username, email, password_hash, full_name) values ('n2', 'n2@x.com', 'x', 'A')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** TC-04: seed 3 vai trò hệ thống. */
    @Test
    void seedsThreeSystemRoles() {
        List<String> systemRoles = jdbc.queryForList(
                "select code from identity.roles where is_system = true and deleted_at is null order by code",
                String.class);
        assertThat(systemRoles).containsExactly("ADMIN", "CUSTOMER", "STAFF");
        assertThat(jdbc.queryForObject("select count(*) from identity.roles", Integer.class)).isEqualTo(3);
    }

    /** TC-05 (0043): seed đúng 14 quyền (12 của V2, user:delete của V5 và role:read của V6), mỗi dòng có code = resource:action. */
    @Test
    void seedsFourteenPermissionsWithCodeEqualToResourceAndAction() {
        List<String> codes = jdbc.queryForList("select code from identity.permissions", String.class);
        assertThat(codes).containsExactlyInAnyOrder(
                "product:read", "product:manage", "order:create", "order:read_own", "order:read", "order:update",
                "order:manage", "inventory:manage", "user:read", "user:update", "user:delete", "role:manage",
                "role:read", "permission:manage");
        Integer mismatched = jdbc.queryForObject(
                "select count(*) from identity.permissions where code <> resource || ':' || action", Integer.class);
        assertThat(mismatched).isZero();
    }

    /** TC-06: ma trận vai trò x quyền CUSTOMER 3 / STAFF 3 / ADMIN 14. */
    @Test
    void seedsRolePermissionMatrix() {
        assertThat(permissionsOf("CUSTOMER")).containsExactlyInAnyOrder(
                "product:read", "order:create", "order:read_own");
        assertThat(permissionsOf("STAFF")).containsExactlyInAnyOrder(
                "product:read", "order:read", "order:update");
        assertThat(permissionsOf("ADMIN")).hasSize(14);
    }

    /** TC-07: email và username trùng khác hoa/thường đều bị DB từ chối. */
    @Test
    void rejectsDuplicateEmailAndUsernameIgnoringCase() {
        insertUser("alice", "a@x.com");
        assertThatThrownBy(() -> insertUser("bob", "A@X.com"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ux_users_email_lower");
        assertThatThrownBy(() -> insertUser("ALICE", "b@x.com"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ux_users_username_lower");
    }

    /** TC-03 (0027): username/email của tài khoản đã xóa mềm KHÔNG được dùng lại (không phân biệt hoa/thường). */
    @Test
    void rejectsReusingEmailAndUsernameAfterSoftDelete() {
        UUID old = insertUser("Customer01", "a@x.com");
        jdbc.update("update identity.users set deleted_at = now() where id = ?", old);

        assertThatThrownBy(() -> insertUser("customer01", "b@x.com"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ux_users_username_lower");
        assertThatThrownBy(() -> insertUser("other", "A@X.COM"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ux_users_email_lower");
        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class)).isEqualTo(1);
    }

    /** TC-02 (0027): hai chỉ mục users là unique trên lower(...) và KHÔNG có điều kiện WHERE; các partial unique khác giữ nguyên. */
    @Test
    void userUniqueIndexesAreUnconditionalAndOthersStayPartial() {
        assertThat(indexDefinition("ux_users_username_lower"))
                .contains("CREATE UNIQUE INDEX").contains("lower((username)::text)").doesNotContain("WHERE");
        assertThat(indexDefinition("ux_users_email_lower"))
                .contains("CREATE UNIQUE INDEX").contains("lower((email)::text)").doesNotContain("WHERE");
        for (String partial : List.of("ux_permissions_code", "ux_user_roles_active",
                "ux_role_permissions_active")) {
            assertThat(indexDefinition(partial)).as(partial).contains("WHERE (deleted_at IS NULL)");
        }
        // V7 (ticket 0044): mã vai trò duy nhất theo upper(code), không lọc xóa mềm; ux_roles_code của V2 đã bị thay.
        assertThat(indexDefinition("uq_roles_code")).contains("CREATE UNIQUE INDEX").contains("upper((code)::text)")
                .doesNotContain("WHERE");
        assertThat(jdbc.queryForObject("select count(*) from pg_indexes where schemaname = 'identity' and indexname = 'ux_roles_code'",
                Integer.class)).isZero();
    }

    /** Lấy định nghĩa (CREATE INDEX ...) của một chỉ mục trong schema identity. */
    private String indexDefinition(String indexName) {
        return jdbc.queryForObject("select indexdef from pg_indexes where schemaname = 'identity' and indexname = ?",
                String.class, indexName);
    }

    /** TC-04 (0027): username là varchar(50) (51 ký tự bị từ chối), email vẫn varchar(255). */
    @Test
    void usernameIsVarchar50AndEmailStaysVarchar255() {
        assertThat(jdbc.queryForObject("select character_maximum_length from information_schema.columns "
                + "where table_schema = 'identity' and table_name = 'users' and column_name = 'username'",
                Integer.class)).isEqualTo(50);
        assertThat(jdbc.queryForObject("select character_maximum_length from information_schema.columns "
                + "where table_schema = 'identity' and table_name = 'users' and column_name = 'email'",
                Integer.class)).isEqualTo(255);

        insertUser("a".repeat(50), "ok@x.com");
        assertThatThrownBy(() -> insertUser("a".repeat(51), "long@x.com"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** TC-01 (0027): checksum của V1, V2, V3, V4 đã commit không đổi (V5 là migration mới, không sửa file cũ). */
    @Test
    void committedMigrationsKeepTheirChecksums() {
        List<Integer> checksums = jdbc.queryForList(
                "select checksum from flyway_schema_history where version in ('1','2','3','4') order by installed_rank",
                Integer.class);
        assertThat(checksums).containsExactly(V1_CHECKSUM, V2_CHECKSUM, V3_CHECKSUM, V4_CHECKSUM);
    }

    /** TC-09: gán trùng vai trò đang hiệu lực bị từ chối. */
    @Test
    void rejectsAssigningActiveRoleTwice() {
        UUID user = insertUser("alice", "a@x.com");
        assignRole(user, roleId("STAFF"));
        assertThatThrownBy(() -> assignRole(user, roleId("STAFF")))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ux_user_roles_active");
    }

    /** TC-10: gán lại vai trò sau khi thu hồi thành công, có 2 dòng. */
    @Test
    void allowsAssigningRoleAgainAfterRevoke() {
        UUID user = insertUser("alice", "a@x.com");
        UUID first = assignRole(user, roleId("STAFF"));
        jdbc.update("update identity.user_roles set deleted_at = now() where id = ?", first);

        assignRole(user, roleId("STAFF"));

        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles where user_id = ?",
                Integer.class, user)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "select count(*) from identity.user_roles where user_id = ? and deleted_at is null",
                Integer.class, user)).isEqualTo(1);
    }

    /** TC-11: gán trùng (role, permission) đang hiệu lực bị từ chối; thu hồi xong thì gán lại được. */
    @Test
    void rejectsDuplicateActiveRolePermissionUntilRevoked() {
        UUID role = jdbc.queryForObject(
                "insert into identity.roles (code, name, is_system) values ('TC_ROLE', 'Test', false) returning id",
                UUID.class);
        UUID permission = jdbc.queryForObject(
                "insert into identity.permissions (code, name, resource, action) "
                        + "values ('tc:read', 'Test', 'tc', 'read') returning id", UUID.class);
        String insert = "insert into identity.role_permissions (role_id, permission_id) values (?, ?)";
        jdbc.update(insert, role, permission);

        assertThatThrownBy(() -> jdbc.update(insert, role, permission))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ux_role_permissions_active");

        jdbc.update("update identity.role_permissions set deleted_at = now() "
                + "where role_id = ? and permission_id = ?", role, permission);
        jdbc.update(insert, role, permission);
        assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions where role_id = ?",
                Integer.class, role)).isEqualTo(2);
    }

    /** TC-12: status ngoài tập hợp lệ và failed_login_attempts âm đều bị từ chối. */
    @Test
    void rejectsInvalidStatusAndNegativeFailedAttempts() {
        assertThatThrownBy(() -> jdbc.update(
                "insert into identity.users (username, email, password_hash, full_name, phone, status) "
                        + "values ('u1', 'u1@x.com', 'x', 'A', '0912345678', 'FOO')"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                "insert into identity.users (username, email, password_hash, full_name, phone, failed_login_attempts) "
                        + "values ('u2', 'u2@x.com', 'x', 'A', '0912345678', -1)"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** TC-13: result của sự kiện ngoài SUCCESS/FAILURE bị từ chối. */
    @Test
    void rejectsInvalidEventResult() {
        assertThatThrownBy(() -> jdbc.update(
                "insert into identity.user_security_events (event_type, result) values ('LOGIN_FAILED', 'MAYBE')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** TC-14: code của quyền không khớp resource:action bị từ chối. */
    @Test
    void rejectsPermissionCodeNotMatchingResourceAndAction() {
        assertThatThrownBy(() -> jdbc.update(
                "insert into identity.permissions (code, name, resource, action) "
                        + "values ('tc:wrong', 'Test', 'tc', 'read')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** TC-15: user_roles trỏ tới user hoặc role không tồn tại bị FK từ chối. */
    @Test
    void rejectsUserRoleWithUnknownUserOrRole() {
        UUID user = insertUser("alice", "a@x.com");
        assertThatThrownBy(() -> assignRole(UUID.randomUUID(), roleId("STAFF")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> assignRole(user, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * TC-16: assigned_by, actor_user_id và user_id của sự kiện là tham chiếu logic, không có FK;
     * toàn schema chỉ có đúng 5 FK nội bộ (4 cũ và refresh_tokens.user_id; TC-04 của 0026).
     */
    @Test
    void logicalReferencesHaveNoForeignKeyAndOnlyFiveForeignKeysExist() {
        UUID user = insertUser("alice", "a@x.com");
        jdbc.update("insert into identity.user_roles (user_id, role_id, assigned_by) values (?, ?, ?)",
                user, roleId("STAFF"), UUID.randomUUID());
        jdbc.update("insert into identity.user_security_events (user_id, actor_user_id, event_type, result) "
                + "values (?, ?, 'ROLE_ASSIGNED', 'SUCCESS')", UUID.randomUUID(), UUID.randomUUID());

        List<String> foreignKeys = jdbc.queryForList(
                "select conrelid::regclass || '.' || a.attname from pg_constraint c "
                        + "join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any(c.conkey) "
                        + "where c.contype = 'f' and c.connamespace = 'identity'::regnamespace",
                String.class);
        assertThat(foreignKeys).containsExactlyInAnyOrder(
                "identity.user_roles.user_id", "identity.user_roles.role_id",
                "identity.role_permissions.role_id", "identity.role_permissions.permission_id",
                "identity.refresh_tokens.user_id");
    }

    /** TC-17: xóa cứng user không ảnh hưởng nhật ký sự kiện (không FK, user_id giữ nguyên). */
    @Test
    void hardDeletingUserKeepsSecurityEventsUntouched() {
        UUID user = insertUser("alice", "a@x.com");
        jdbc.update("insert into identity.user_security_events (user_id, event_type, result) "
                + "values (?, 'LOGIN_SUCCESS', 'SUCCESS')", user);

        jdbc.update("delete from identity.users where id = ?", user);

        List<UUID> remaining = jdbc.query("select user_id from identity.user_security_events",
                (rs, i) -> rs.getObject("user_id", UUID.class));
        assertThat(remaining).containsExactly(user);
    }

    /** Quyết định ADR 0009: DB không check event_type (danh sách còn mở rộng), nên giá trị mới vẫn ghi được. */
    @Test
    void doesNotConstrainEventTypeInDatabase() {
        jdbc.update("insert into identity.user_security_events (event_type, result) values ('FUTURE_EVENT', 'SUCCESS')");
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events", Integer.class))
                .isEqualTo(1);
    }

    /** TC-28: cấu hình hibernate.jdbc.time_zone=UTC và mọi cột thời gian của identity là timestamptz. */
    @Test
    void timeZoneIsUtcAndAllTimeColumnsAreTimestamptz() {
        assertThat(environment.getProperty("spring.jpa.properties.hibernate.jdbc.time_zone")).isEqualTo("UTC");
        List<String> nonTimestamptz = jdbc.queryForList(
                "select table_name || '.' || column_name from information_schema.columns "
                        + "where table_schema = 'identity' and table_name <> 'flyway_schema_history' "
                        + "and (column_name like '%\\_at' or column_name = 'locked_until') "
                        + "and data_type <> 'timestamp with time zone'",
                String.class);
        assertThat(nonTimestamptz).isEmpty();
    }

    /** Chèn một refresh token hợp lệ (hết hạn sau 1 ngày) với hash cho trước, trả về id. */
    private UUID insertToken(UUID userId, String hash) {
        return jdbc.queryForObject(
                "insert into identity.refresh_tokens (user_id, family_id, token_hash, expires_at) "
                        + "values (?, gen_random_uuid(), ?, now() + interval '1 day') returning id",
                UUID.class, userId, hash);
    }

    /** Chuỗi hex giả dài đúng n ký tự dùng làm token_hash. */
    private static String hash(int length) {
        return "a".repeat(length);
    }

    /** TC-02 (0026): refresh_tokens có đúng 10 cột với kiểu, độ dài và NOT NULL đúng đặc tả ADR 0013. */
    @Test
    void refreshTokensHasExactlyTheSpecifiedColumns() {
        List<java.util.Map<String, Object>> rows = jdbc.queryForList(
                "select column_name, data_type, character_maximum_length as len, is_nullable, column_default "
                        + "from information_schema.columns where table_schema = 'identity' "
                        + "and table_name = 'refresh_tokens'");
        java.util.Map<String, java.util.Map<String, Object>> byName = new java.util.HashMap<>();
        rows.forEach(r -> byName.put((String) r.get("column_name"), r));

        assertThat(byName.keySet()).containsExactlyInAnyOrder("id", "user_id", "family_id", "token_hash", "expires_at",
                "revoked_at", "replaced_by", "ip_address", "user_agent", "created_at");
        assertThat(byName.get("id")).containsEntry("data_type", "uuid");
        assertThat(byName.get("user_id")).containsEntry("data_type", "uuid").containsEntry("is_nullable", "NO");
        assertThat(byName.get("family_id")).containsEntry("data_type", "uuid").containsEntry("is_nullable", "NO");
        assertThat(byName.get("token_hash")).containsEntry("len", 64).containsEntry("is_nullable", "NO");
        assertThat(byName.get("expires_at")).containsEntry("data_type", "timestamp with time zone")
                .containsEntry("is_nullable", "NO");
        assertThat(byName.get("revoked_at")).containsEntry("data_type", "timestamp with time zone")
                .containsEntry("is_nullable", "YES");
        assertThat(byName.get("replaced_by")).containsEntry("data_type", "uuid").containsEntry("is_nullable", "YES");
        assertThat(byName.get("ip_address")).containsEntry("len", 45).containsEntry("is_nullable", "YES");
        assertThat(byName.get("user_agent")).containsEntry("len", 500).containsEntry("is_nullable", "YES");
        assertThat(byName.get("created_at")).containsEntry("is_nullable", "NO");
        assertThat((String) byName.get("created_at").get("column_default")).contains("now()");
    }

    /** TC-03 (0026): token_hash trùng bị ux_refresh_tokens_token_hash từ chối; 65 ký tự vượt varchar(64). */
    @Test
    void rejectsDuplicateTokenHashAndOverlongHash() {
        UUID user = insertUser("alice", "a@x.com");
        insertToken(user, hash(64));

        assertThatThrownBy(() -> insertToken(user, hash(64)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ux_refresh_tokens_token_hash");
        assertThatThrownBy(() -> insertToken(user, hash(65))).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** TC-04 (0026): user_id không tồn tại bị FK từ chối; replaced_by là tham chiếu logic (giá trị bất kỳ vẫn ghi được). */
    @Test
    void rejectsUnknownUserAndLeavesReplacedByUnconstrained() {
        assertThatThrownBy(() -> insertToken(UUID.randomUUID(), hash(60)))
                .isInstanceOf(DataIntegrityViolationException.class);

        UUID user = insertUser("alice", "a@x.com");
        jdbc.update("insert into identity.refresh_tokens (user_id, family_id, token_hash, expires_at, replaced_by) "
                + "values (?, gen_random_uuid(), ?, now() + interval '1 day', gen_random_uuid())", user, hash(61));
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_tokens", Integer.class)).isEqualTo(1);
    }

    /** TC-05 (0026): expires_at <= created_at bị ck_refresh_tokens_expiry từ chối. */
    @Test
    void rejectsExpiryNotAfterCreation() {
        UUID user = insertUser("alice", "a@x.com");
        String insert = "insert into identity.refresh_tokens (user_id, family_id, token_hash, expires_at, created_at) "
                + "values (?, gen_random_uuid(), ?, ?::timestamptz, '2026-12-22T10:00:00Z')";

        assertThatThrownBy(() -> jdbc.update(insert, user, hash(50), "2026-12-22T10:00:00Z"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_refresh_tokens_expiry");
        assertThatThrownBy(() -> jdbc.update(insert, user, hash(51), "2026-12-22T09:59:59Z"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_refresh_tokens_expiry");
        jdbc.update(insert, user, hash(52), "2026-12-22T10:00:01Z");
    }

    /** TC-06 (0026): có hai chỉ mục tra cứu theo user_id và family_id. */
    @Test
    void refreshTokensHasLookupIndexes() {
        List<String> indexes = jdbc.queryForList(
                "select indexname from pg_indexes where schemaname = 'identity' and tablename = 'refresh_tokens'",
                String.class);
        assertThat(indexes).contains("ix_refresh_tokens_user_id", "ix_refresh_tokens_family_id",
                "ux_refresh_tokens_token_hash");
    }
}
