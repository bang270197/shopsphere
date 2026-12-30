package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm migration {@code V6__identity_role_read_permission.sql} (ticket 0043, ADR 0029 điểm 1) bằng Flyway thật trên
 * Postgres 16 thật, mỗi ca một database riêng: DB mới V1 đến V6; DB đã ở V5 có dữ liệu nâng lên V6 (dữ liệu cũ nguyên vẹn,
 * checksum V1 đến V5 không đổi); idempotent khi quyền đã có sẵn hoặc chỉ có bản xóa mềm; chạy lại không đổi. Ánh xạ XR-21.
 */
@Testcontainers
class RoleReadMigrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final List<String> V5_ADMIN_PERMISSIONS = List.of("product:read", "product:manage", "order:create",
            "order:read_own", "order:read", "order:update", "order:manage", "inventory:manage", "user:read",
            "user:update", "user:delete", "role:manage", "permission:manage");

    /** Một database trống kèm JdbcTemplate và cấu hình Flyway. */
    private record Db(String url, JdbcTemplate jdbc) {
        Flyway flyway(String target) {
            return Flyway.configure().dataSource(url, postgres.getUsername(), postgres.getPassword())
                    .locations("classpath:db/migration").target(target).load();
        }
    }

    private Db newDatabase() throws Exception {
        String name = "mig_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                Statement s = c.createStatement()) {
            s.execute("create database " + name);
        }
        String url = postgres.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + name + "$1");
        return new Db(url, new JdbcTemplate(new DriverManagerDataSource(url, postgres.getUsername(), postgres.getPassword())));
    }

    private static List<String> permissionsOf(JdbcTemplate jdbc, String role) {
        return jdbc.queryForList("select p.code from identity.role_permissions rp join identity.roles r on r.id = rp.role_id "
                + "join identity.permissions p on p.id = rp.permission_id where r.code = ? and rp.deleted_at is null "
                + "and p.deleted_at is null order by p.code", String.class, role);
    }

    private static List<Integer> checksums(JdbcTemplate jdbc) {
        return jdbc.queryForList("select checksum from flyway_schema_history where version in ('1','2','3','4','5') "
                + "order by installed_rank", Integer.class);
    }

    /** XR-21: DB mới V1 đến V6: ADMIN đủ 14 quyền gồm role:read; STAFF/CUSTOMER vẫn 3, không có role:read; role:manage còn nguyên. */
    @Test
    void freshDatabaseGetsFourteenAdminPermissions() throws Exception {
        Db db = newDatabase();

        db.flyway("latest").migrate();

        List<String> admin = permissionsOf(db.jdbc, "ADMIN");
        assertThat(admin).hasSize(14).contains("role:read", "role:manage").containsAll(V5_ADMIN_PERMISSIONS);
        assertThat(permissionsOf(db.jdbc, "STAFF")).containsExactlyInAnyOrder("product:read", "order:read", "order:update");
        assertThat(permissionsOf(db.jdbc, "CUSTOMER")).containsExactlyInAnyOrder("product:read", "order:create", "order:read_own");
        assertThat(db.jdbc.queryForObject("select count(*) from identity.permissions", Integer.class)).isEqualTo(14);
        assertThat(db.jdbc.queryForObject("select count(*) from identity.role_permissions", Integer.class)).isEqualTo(20);
        assertThat(db.jdbc.queryForMap("select resource, action, code from identity.permissions where code = 'role:read'"))
                .containsEntry("resource", "role").containsEntry("action", "read").containsEntry("code", "role:read");
        assertThat(db.jdbc.queryForList("select version from flyway_schema_history where success order by installed_rank",
                String.class)).containsExactly("1", "2", "3", "4", "5", "6");
    }

    /** XR-21: DB đã ở V5 có dữ liệu nâng lên V6: dữ liệu cũ nguyên vẹn, checksum V1-V5 không đổi, chỉ ADMIN được cấp; chạy lại không đổi. */
    @Test
    void upgradeFromV5WithDataKeepsEverythingAndIsRerunnable() throws Exception {
        Db db = newDatabase();
        db.flyway("5").migrate();
        JdbcTemplate jdbc = db.jdbc;
        UUID admin = insertUser(jdbc, "mig_admin", "mig_admin@example.com");
        UUID customer = insertUser(jdbc, "mig_customer", "mig_customer@example.com");
        jdbc.update("insert into identity.user_roles (user_id, role_id) select ?, id from identity.roles where code = 'ADMIN'", admin);
        jdbc.update("insert into identity.user_roles (user_id, role_id) select ?, id from identity.roles where code = 'CUSTOMER'", customer);
        jdbc.update("insert into identity.refresh_tokens (user_id, family_id, token_hash, expires_at) "
                + "values (?, gen_random_uuid(), 'hash-mig-0001', now() + interval '7 days')", customer);
        jdbc.update("insert into identity.user_security_events (user_id, event_type, result) values (?, 'LOGIN_SUCCESS', 'SUCCESS')", admin);
        List<Integer> before = checksums(jdbc);
        assertThat(permissionsOf(jdbc, "ADMIN")).hasSize(13).doesNotContain("role:read");

        db.flyway("latest").migrate();

        assertThat(checksums(jdbc)).isEqualTo(before).hasSize(5);
        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_tokens", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events", Integer.class)).isEqualTo(1);
        assertThat(permissionsOf(jdbc, "ADMIN")).hasSize(14).contains("role:read").containsAll(V5_ADMIN_PERMISSIONS);
        assertThat(permissionsOf(jdbc, "STAFF")).hasSize(3).doesNotContain("role:read");
        assertThat(permissionsOf(jdbc, "CUSTOMER")).hasSize(3).doesNotContain("role:read");
        assertThat(jdbc.queryForObject("select count(*) from identity.permissions where code = 'role:read'", Integer.class)).isEqualTo(1);

        db.flyway("latest").migrate();
        assertThat(jdbc.queryForObject("select count(*) from identity.permissions where code = 'role:read'", Integer.class)).isEqualTo(1);
        assertThat(permissionsOf(jdbc, "ADMIN")).hasSize(14);
        assertThat(db.flyway("latest").info().applied()).hasSize(6);
    }

    /** XR-21 (an toàn): role:read đã có sẵn (chèn tay, kể cả đã cấp cho ADMIN) → V6 vẫn thành công, không trùng. */
    @Test
    void migrationIsSafeWhenPermissionAlreadyExists() throws Exception {
        Db db = newDatabase();
        db.flyway("5").migrate();
        JdbcTemplate jdbc = db.jdbc;
        jdbc.update("insert into identity.permissions (code, name, resource, action) values ('role:read', 'Xem tay', 'role', 'read')");
        jdbc.update("insert into identity.role_permissions (role_id, permission_id) select r.id, p.id from identity.roles r, "
                + "identity.permissions p where r.code = 'ADMIN' and p.code = 'role:read'");

        db.flyway("latest").migrate();

        assertThat(jdbc.queryForObject("select count(*) from identity.permissions where code = 'role:read' and deleted_at is null",
                Integer.class)).isEqualTo(1);
        assertThat(permissionsOf(jdbc, "ADMIN")).hasSize(14);
        assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions rp join identity.permissions p "
                + "on p.id = rp.permission_id where p.code = 'role:read'", Integer.class)).isEqualTo(1);
    }

    /** XR-21 (an toàn): chỉ có bản role:read xóa mềm → V6 chèn bản mới hiệu lực và cấp cho ADMIN, bản cũ giữ nguyên. */
    @Test
    void migrationAddsActivePermissionWhenOnlySoftDeletedOneExists() throws Exception {
        Db db = newDatabase();
        db.flyway("5").migrate();
        JdbcTemplate jdbc = db.jdbc;
        jdbc.update("insert into identity.permissions (code, name, resource, action, deleted_at) "
                + "values ('role:read', 'Cũ', 'role', 'read', now())");

        db.flyway("latest").migrate();

        assertThat(jdbc.queryForObject("select count(*) from identity.permissions where code = 'role:read'", Integer.class)).isEqualTo(2);
        assertThat(permissionsOf(jdbc, "ADMIN")).hasSize(14).contains("role:read");
    }

    private static UUID insertUser(JdbcTemplate jdbc, String username, String email) {
        return jdbc.queryForObject("insert into identity.users (username, email, password_hash, full_name, phone) "
                + "values (?, ?, 'x', 'A', '0912345678') returning id", UUID.class, username, email);
    }
}
