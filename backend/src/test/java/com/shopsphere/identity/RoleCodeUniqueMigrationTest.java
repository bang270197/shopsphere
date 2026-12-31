package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm migration {@code V7__identity_role_code_unique.sql} (ticket 0044, ADR 0030 điểm 1) bằng Flyway thật trên Postgres 16 thật,
 * mỗi ca một database riêng: DB mới V1 đến V7; DB đã ở V6 có dữ liệu nâng lên V7 (dữ liệu nguyên vẹn, checksum V1 đến V6 không đổi);
 * chạy lại không đổi; DB có hai code chỉ khác hoa/thường (kể cả đã xóa mềm) thì migration thất bại rõ ràng và không sửa dữ liệu.
 * Ánh xạ XC-31, XC-32.
 */
@Testcontainers
class RoleCodeUniqueMigrationTest {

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

    private static String indexDef(JdbcTemplate jdbc, String name) {
        List<String> defs = jdbc.queryForList("select indexdef from pg_indexes where schemaname = 'identity' and indexname = ?",
                String.class, name);
        return defs.isEmpty() ? null : defs.get(0);
    }

    private static List<Integer> checksums(JdbcTemplate jdbc) {
        return jdbc.queryForList("select checksum from flyway_schema_history where version in ('1','2','3','4','5','6') "
                + "order by installed_rank", Integer.class);
    }

    /** XC-31: DB mới V1 đến V7: có uq_roles_code (upper(code), không WHERE), không còn ux_roles_code; ba role seed nguyên. */
    @Test
    void freshDatabaseHasUnconditionalUpperIndex() throws Exception {
        Db db = newDatabase();

        db.flyway("latest").migrate();

        assertThat(indexDef(db.jdbc, "uq_roles_code")).contains("CREATE UNIQUE INDEX").contains("upper((code)::text)")
                .doesNotContain("WHERE");
        assertThat(indexDef(db.jdbc, "ux_roles_code")).isNull();
        assertThat(db.jdbc.queryForList("select code from identity.roles order by code", String.class))
                .containsExactly("ADMIN", "CUSTOMER", "STAFF");
        assertThat(db.jdbc.queryForList("select version from flyway_schema_history where success order by installed_rank",
                String.class)).containsExactly("1", "2", "3", "4", "5", "6", "7");
    }

    /** XC-31: DB đã ở V6 có dữ liệu nâng lên V7: dữ liệu nguyên vẹn, checksum V1-V6 không đổi; chạy lại không đổi; chỉ mục mới chặn mã trùng hoa/thường kể cả đã xóa mềm. */
    @Test
    void upgradeFromV6WithDataKeepsEverythingAndIsRerunnable() throws Exception {
        Db db = newDatabase();
        db.flyway("6").migrate();
        JdbcTemplate jdbc = db.jdbc;
        jdbc.update("insert into identity.roles (code, name, is_system) values ('SUPPORT', 'Hỗ trợ', false)");
        jdbc.update("insert into identity.roles (code, name, is_system, deleted_at) values ('OLD_ROLE', 'Cũ', false, now())");
        UUID user = jdbc.queryForObject("insert into identity.users (username, email, password_hash, full_name, phone) "
                + "values ('mig_user', 'mig_user@example.com', 'x', 'A', '0912345678') returning id", UUID.class);
        jdbc.update("insert into identity.user_roles (user_id, role_id) select ?, id from identity.roles where code = 'CUSTOMER'", user);
        List<Integer> before = checksums(jdbc);
        int permissions = jdbc.queryForObject("select count(*) from identity.role_permissions", Integer.class);
        assertThat(indexDef(jdbc, "ux_roles_code")).contains("WHERE");

        db.flyway("latest").migrate();

        assertThat(checksums(jdbc)).isEqualTo(before).hasSize(6);
        assertThat(jdbc.queryForObject("select count(*) from identity.roles", Integer.class)).isEqualTo(5);
        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.user_roles", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from identity.role_permissions", Integer.class)).isEqualTo(permissions);
        assertThat(indexDef(jdbc, "uq_roles_code")).doesNotContain("WHERE");
        assertThat(indexDef(jdbc, "ux_roles_code")).isNull();
        assertThatThrownBy(() -> jdbc.update("insert into identity.roles (code, name) values ('support', 'x')"))
                .isInstanceOf(DuplicateKeyException.class).hasMessageContaining("uq_roles_code");
        assertThatThrownBy(() -> jdbc.update("insert into identity.roles (code, name) values ('Old_Role', 'x')"))
                .isInstanceOf(DuplicateKeyException.class).hasMessageContaining("uq_roles_code");

        db.flyway("latest").migrate();
        assertThat(db.flyway("latest").info().applied()).hasSize(7);
        assertThat(indexDef(jdbc, "uq_roles_code")).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from identity.roles", Integer.class)).isEqualTo(5);
    }

    /** XC-31: nội dung SQL chạy lại trực tiếp (IF NOT EXISTS / IF EXISTS) không lỗi và không đổi gì. */
    @Test
    void scriptItselfIsIdempotent() throws Exception {
        Db db = newDatabase();
        db.flyway("latest").migrate();
        String sql = new String(getClass().getResourceAsStream("/db/migration/V7__identity_role_code_unique.sql").readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);

        db.jdbc.execute(sql);

        assertThat(indexDef(db.jdbc, "uq_roles_code")).isNotNull();
        assertThat(indexDef(db.jdbc, "ux_roles_code")).isNull();
    }

    /** XC-32: DB có hai code chỉ khác hoa/thường (một bản đã xóa mềm, V2 cho phép) → V7 thất bại rõ ràng, dữ liệu và chỉ mục cũ giữ nguyên. */
    @Test
    void duplicateCodesDifferingByCaseFailTheMigrationWithoutChangingData() throws Exception {
        Db db = newDatabase();
        db.flyway("6").migrate();
        JdbcTemplate jdbc = db.jdbc;
        jdbc.update("insert into identity.roles (code, name, is_system, deleted_at) values ('Support', 'Cũ', false, now())");
        jdbc.update("insert into identity.roles (code, name, is_system) values ('SUPPORT', 'Mới', false)");

        assertThatThrownBy(() -> db.flyway("latest").migrate()).hasMessageContaining("V7")
                .hasMessageContaining("khac hoa/thuong");

        assertThat(jdbc.queryForObject("select count(*) from identity.roles where upper(code) = 'SUPPORT'", Integer.class)).isEqualTo(2);
        assertThat(indexDef(jdbc, "ux_roles_code")).isNotNull();
        assertThat(indexDef(jdbc, "uq_roles_code")).isNull();
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where version = '7' and success", Integer.class))
                .isZero();
    }
}
