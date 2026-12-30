package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm migration {@code V5__identity_user_delete_permission.sql} (ticket 0042, ADR 0028 điểm 1) bằng Flyway thật trên
 * Postgres 16 thật, mỗi ca một database riêng: (1) DB mới V1 đến V5; (2) DB đã ở V4 <b>có dữ liệu</b> nâng lên V5, dữ liệu
 * cũ nguyên vẹn và checksum V1 đến V4 không đổi; (3) idempotent khi quyền đã có sẵn (do vận hành chèn tay) hoặc có bản đã
 * xóa mềm. Ánh xạ XD-27, XD-28.
 */
@Testcontainers
class UserDeleteMigrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final List<String> OLD_PERMISSIONS = List.of("product:read", "product:manage", "order:create",
            "order:read_own", "order:read", "order:update", "order:manage", "inventory:manage", "user:read",
            "user:update", "role:manage", "permission:manage");

    /** Tạo một database trống và trả về JdbcTemplate + tham số kết nối Flyway. */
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
        return jdbc.queryForList("select checksum from flyway_schema_history where version in ('1','2','3','4') "
                + "order by installed_rank", Integer.class);
    }

    /** XD-28: DB mới chạy V1 đến V5 thành công; ADMIN đủ 13 quyền gồm user:delete; STAFF/CUSTOMER vẫn 3 quyền, không có user:delete. */
    @Test
    void freshDatabaseGetsThirteenAdminPermissions() throws Exception {
        Db db = newDatabase();

        db.flyway("latest").migrate();

        List<String> admin = permissionsOf(db.jdbc, "ADMIN");
        assertThat(admin).hasSize(13).contains("user:delete").containsAll(OLD_PERMISSIONS);
        assertThat(permissionsOf(db.jdbc, "STAFF")).containsExactlyInAnyOrder("product:read", "order:read", "order:update");
        assertThat(permissionsOf(db.jdbc, "CUSTOMER")).containsExactlyInAnyOrder("product:read", "order:create", "order:read_own");
        assertThat(db.jdbc.queryForObject("select count(*) from identity.permissions", Integer.class)).isEqualTo(13);
        assertThat(db.jdbc.queryForObject("select count(*) from identity.role_permissions", Integer.class)).isEqualTo(19);
        assertThat(db.jdbc.queryForMap("select resource, action, code, name from identity.permissions where code = 'user:delete'"))
                .containsEntry("resource", "user").containsEntry("action", "delete").containsEntry("code", "user:delete");
        assertThat(db.jdbc.queryForList("select version from flyway_schema_history where success order by installed_rank",
                String.class)).containsExactly("1", "2", "3", "4", "5");
    }

    /** XD-27: DB đã ở V4 có user/vai trò/token/sự kiện nâng lên V5: thành công, dữ liệu cũ nguyên vẹn, checksum V1-V4 không đổi, chỉ ADMIN được cấp quyền mới. */
    @Test
    void upgradeFromV4WithDataKeepsEverything() throws Exception {
        Db db = newDatabase();
        db.flyway("4").migrate();
        JdbcTemplate jdbc = db.jdbc;
        UUID admin = insertUser(jdbc, "mig_admin", "mig_admin@example.com");
        UUID customer = insertUser(jdbc, "mig_customer", "mig_customer@example.com");
        jdbc.update("insert into identity.user_roles (user_id, role_id) select ?, id from identity.roles where code = 'ADMIN'", admin);
        jdbc.update("insert into identity.user_roles (user_id, role_id) select ?, id from identity.roles where code = 'CUSTOMER'", customer);
        jdbc.update("insert into identity.refresh_tokens (user_id, family_id, token_hash, expires_at) "
                + "values (?, gen_random_uuid(), 'hash-mig-0001', now() + interval '7 days')", customer);
        jdbc.update("insert into identity.user_security_events (user_id, event_type, result) values (?, 'LOGIN_SUCCESS', 'SUCCESS')", admin);
        List<Integer> before = checksums(jdbc);
        assertThat(permissionsOf(jdbc, "ADMIN")).hasSize(12).doesNotContain("user:delete");
        long usersBefore = jdbc.queryForObject("select count(*) from identity.users", Long.class);

        db.flyway("latest").migrate();

        assertThat(checksums(jdbc)).isEqualTo(before).hasSize(4);
        assertThat(jdbc.queryForObject("select count(*) from identity.users", Long.class)).isEqualTo(usersBefore);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from identity.refresh_tokens", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_security_events", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.users where deleted_at is not null", Integer.class)).isZero();
        assertThat(permissionsOf(jdbc, "ADMIN")).hasSize(13).contains("user:delete").containsAll(OLD_PERMISSIONS);
        assertThat(permissionsOf(jdbc, "STAFF")).hasSize(3).doesNotContain("user:delete");
        assertThat(permissionsOf(jdbc, "CUSTOMER")).hasSize(3).doesNotContain("user:delete");
        assertThat(jdbc.queryForObject("select count(*) from identity.permissions where code = 'user:delete'", Integer.class)).isEqualTo(1);
        List<MigrationInfo> applied = List.of(db.flyway("latest").info().applied());
        assertThat(applied).hasSize(5).allMatch(i -> i.getState().isApplied());
    }

    /** XD-27 (an toàn): quyền user:delete đã có sẵn (chèn tay, kể cả đã cấp cho ADMIN) → V5 vẫn thành công, không trùng. */
    @Test
    void migrationIsSafeWhenPermissionAlreadyExists() throws Exception {
        Db db = newDatabase();
        db.flyway("4").migrate();
        JdbcTemplate jdbc = db.jdbc;
        jdbc.update("insert into identity.permissions (code, name, resource, action) values ('user:delete', 'Xóa tay', 'user', 'delete')");
        jdbc.update("insert into identity.role_permissions (role_id, permission_id) select r.id, p.id from identity.roles r, "
                + "identity.permissions p where r.code = 'ADMIN' and p.code = 'user:delete'");

        db.flyway("latest").migrate();

        assertThat(jdbc.queryForObject("select count(*) from identity.permissions where code = 'user:delete' and deleted_at is null",
                Integer.class)).isEqualTo(1);
        assertThat(permissionsOf(jdbc, "ADMIN")).hasSize(13);
        assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions rp join identity.permissions p "
                + "on p.id = rp.permission_id where p.code = 'user:delete'", Integer.class)).isEqualTo(1);
    }

    /** XD-27 (an toàn): đã có bản user:delete xóa mềm (thu hồi) → V5 chèn bản mới hiệu lực và cấp cho ADMIN, bản cũ giữ nguyên. */
    @Test
    void migrationAddsActivePermissionWhenOnlySoftDeletedOneExists() throws Exception {
        Db db = newDatabase();
        db.flyway("4").migrate();
        JdbcTemplate jdbc = db.jdbc;
        jdbc.update("insert into identity.permissions (code, name, resource, action, deleted_at) "
                + "values ('user:delete', 'Cũ', 'user', 'delete', now())");

        db.flyway("latest").migrate();

        assertThat(jdbc.queryForObject("select count(*) from identity.permissions where code = 'user:delete'", Integer.class)).isEqualTo(2);
        assertThat(permissionsOf(jdbc, "ADMIN")).hasSize(13).contains("user:delete");
    }

    private static UUID insertUser(JdbcTemplate jdbc, String username, String email) {
        return jdbc.queryForObject("insert into identity.users (username, email, password_hash, full_name, phone) "
                + "values (?, ?, 'x', 'A', '0912345678') returning id", UUID.class, username, email);
    }
}
