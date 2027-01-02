package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm migration {@code V8__identity_role_version.sql} (ticket 0045, ADR 0031 điểm 1) bằng Flyway thật trên Postgres 16 thật, mỗi ca
 * một database riêng: DB mới V1 đến V8; DB đã ở V7 có dữ liệu (kể cả vai trò đã xóa mềm) nâng lên V8 với {@code version = 0} cho mọi dòng,
 * checksum V1 đến V7 không đổi; chạy lại không đổi; vai trò thêm sau V8 mặc định {@code version = 0}. Ánh xạ XRU-26.
 */
@Testcontainers
class RoleVersionMigrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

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

    private static List<Integer> checksums(JdbcTemplate jdbc) {
        return jdbc.queryForList("select checksum from flyway_schema_history where version in ('1','2','3','4','5','6','7') "
                + "order by installed_rank", Integer.class);
    }

    private static Map<String, Object> versionColumn(JdbcTemplate jdbc) {
        return jdbc.queryForMap("select data_type, is_nullable, column_default from information_schema.columns "
                + "where table_schema = 'identity' and table_name = 'roles' and column_name = 'version'");
    }

    /** XRU-26: DB mới V1 đến V8: cột version bigint NOT NULL DEFAULT 0; ba role seed có version 0; lịch sử Flyway 1..8. */
    @Test
    void freshDatabaseHasVersionColumn() throws Exception {
        Db db = newDatabase();

        db.flyway("latest").migrate();

        Map<String, Object> col = versionColumn(db.jdbc);
        assertThat(col.get("data_type")).isEqualTo("bigint");
        assertThat(col.get("is_nullable")).isEqualTo("NO");
        assertThat(String.valueOf(col.get("column_default"))).isEqualTo("0");
        assertThat(db.jdbc.queryForList("select version from identity.roles", Long.class)).hasSize(3).containsOnly(0L);
        assertThat(db.jdbc.queryForList("select version from flyway_schema_history where success order by installed_rank", String.class))
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8");
        db.jdbc.update("insert into identity.roles (code, name) values ('NEW_ROLE', 'x')");
        assertThat(db.jdbc.queryForObject("select version from identity.roles where code = 'NEW_ROLE'", Long.class)).isZero();
    }

    /** XRU-26: DB đã ở V7 có dữ liệu nâng lên V8: mọi dòng (kể cả đã xóa mềm) version = 0, dữ liệu nguyên vẹn, checksum V1-V7 không đổi; chạy lại không đổi. */
    @Test
    void upgradeFromV7WithDataKeepsEverythingAndIsRerunnable() throws Exception {
        Db db = newDatabase();
        db.flyway("7").migrate();
        JdbcTemplate jdbc = db.jdbc;
        jdbc.update("insert into identity.roles (code, name, description, is_system, is_assignable) values ('SUPPORT', 'Hỗ trợ', 'Mô tả', false, false)");
        jdbc.update("insert into identity.roles (code, name, is_system, deleted_at) values ('OLD_ROLE', 'Cũ', false, now())");
        UUID user = jdbc.queryForObject("insert into identity.users (username, email, password_hash, full_name, phone) "
                + "values ('mig_user', 'mig_user@example.com', 'x', 'A', '0912345678') returning id", UUID.class);
        jdbc.update("insert into identity.user_roles (user_id, role_id) select ?, id from identity.roles where code = 'SUPPORT'", user);
        List<Integer> before = checksums(jdbc);
        int permissions = jdbc.queryForObject("select count(*) from identity.role_permissions", Integer.class);
        List<Map<String, Object>> rolesBefore = jdbc.queryForList("select id, code, name, description, is_system, is_assignable, "
                + "created_at, updated_at, deleted_at from identity.roles order by code");
        assertThat(jdbc.queryForList("select column_name from information_schema.columns where table_schema = 'identity' "
                + "and table_name = 'roles' and column_name = 'version'", String.class)).isEmpty();

        db.flyway("8").migrate();

        assertThat(checksums(jdbc)).isEqualTo(before).hasSize(7);
        assertThat(jdbc.queryForList("select id, code, name, description, is_system, is_assignable, created_at, updated_at, deleted_at "
                + "from identity.roles order by code")).isEqualTo(rolesBefore);
        assertThat(jdbc.queryForList("select version from identity.roles", Long.class)).hasSize(5).containsOnly(0L);
        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions", Integer.class)).isEqualTo(permissions);

        db.flyway("8").migrate();
        assertThat(db.flyway("8").info().applied()).hasSize(8);
        assertThat(checksums(jdbc)).isEqualTo(before);
        assertThat(jdbc.queryForList("select version from identity.roles", Long.class)).containsOnly(0L);
    }

    /** XRU-26: nội dung SQL chạy lại trực tiếp (IF NOT EXISTS) không lỗi và không đổi dữ liệu (version đã tăng vẫn giữ). */
    @Test
    void scriptItselfIsIdempotent() throws Exception {
        Db db = newDatabase();
        db.flyway("8").migrate();
        db.jdbc.update("update identity.roles set version = 5 where code = 'ADMIN'");
        String sql = new String(getClass().getResourceAsStream("/db/migration/V8__identity_role_version.sql").readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);

        db.jdbc.execute(sql);

        assertThat(db.jdbc.queryForObject("select version from identity.roles where code = 'ADMIN'", Long.class)).isEqualTo(5L);
        assertThat(versionColumn(db.jdbc).get("data_type")).isEqualTo("bigint");
    }
}
