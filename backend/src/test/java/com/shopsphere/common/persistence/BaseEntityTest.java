package com.shopsphere.common.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.Permission;
import com.shopsphere.identity.domain.RefreshToken;
import com.shopsphere.identity.domain.Role;
import com.shopsphere.identity.domain.RolePermission;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserRole;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.repository.UserRepository;
import jakarta.persistence.Column;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm tra các lớp entity dùng chung ở {@code common/persistence} trên Postgres thật: id UUID, mốc tạo/sửa,
 * xóa mềm, và việc mỗi entity chỉ mang đúng các cột của bảng mình (không thêm cột ngoài tài liệu thiết kế).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class BaseEntityTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    UserRepository users;

    @Autowired
    TestEntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    /** Tạo một người dùng giả chưa lưu. */
    private User newUser() {
        return new User("base", "base@example.com", "hash", "Base User", "0912345678");
    }

    /** Tên cột (snake_case) của mọi trường lưu trữ trong chuỗi kế thừa của một entity. */
    private Set<String> mappedColumns(Class<?> type) {
        Set<String> columns = new HashSet<>();
        for (Class<?> c = type; c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                Column column = f.getAnnotation(Column.class);
                String explicit = column == null ? "" : column.name();
                columns.add(explicit.isEmpty() ? f.getName().replaceAll("([A-Z])", "_$1").toLowerCase() : explicit);
            }
        }
        return columns;
    }

    /** Tên cột thật của một bảng trong schema identity. */
    private Set<String> tableColumns(String table) {
        return new HashSet<>(jdbc.queryForList(
                "select column_name from information_schema.columns "
                        + "where table_schema = 'identity' and table_name = ?", String.class, table));
    }

    /** Id UUID do lớp cha {@code BaseEntity} sinh khi lưu lần đầu. */
    @Test
    void idIsGeneratedUuidFromBaseEntity() {
        User saved = users.saveAndFlush(newUser());

        assertThat(saved.getId()).isNotNull().isInstanceOf(UUID.class);
        assertThat(BaseEntity.class).isAssignableFrom(User.class).isAssignableFrom(SecurityEvent.class)
                .isAssignableFrom(UserRole.class).isAssignableFrom(RolePermission.class)
                .isAssignableFrom(Role.class).isAssignableFrom(Permission.class);
    }

    /** createdAt được đặt ở lần lưu đầu và không bao giờ đổi. */
    @Test
    void createdAtIsSetOnFirstSaveAndNeverChanges() throws InterruptedException {
        User saved = users.saveAndFlush(newUser());
        em.clear();
        Instant created = users.findById(saved.getId()).orElseThrow().getCreatedAt();
        assertThat(created).isNotNull();

        Thread.sleep(20);
        User loaded = users.findById(saved.getId()).orElseThrow();
        loaded.lock();
        users.saveAndFlush(loaded);
        em.clear();

        assertThat(users.findById(saved.getId()).orElseThrow().getCreatedAt()).isEqualTo(created);
    }

    /** updatedAt bằng createdAt khi tạo và tăng lên khi sửa. */
    @Test
    void updatedAtEqualsCreatedAtOnInsertAndMovesOnUpdate() throws InterruptedException {
        User saved = users.saveAndFlush(newUser());
        assertThat(saved.getUpdatedAt()).isEqualTo(saved.getCreatedAt());
        em.clear();

        User loaded = users.findById(saved.getId()).orElseThrow();
        Instant before = loaded.getUpdatedAt();
        Thread.sleep(20);
        loaded.lock();
        users.saveAndFlush(loaded);
        em.clear();

        User after = users.findById(saved.getId()).orElseThrow();
        assertThat(after.getUpdatedAt()).isAfter(before);
        assertThat(after.getUpdatedAt()).isAfter(after.getCreatedAt());
    }

    /** markDeleted ghi deleted_at xuống DB và isDeleted phản ánh đúng. */
    @Test
    void markDeletedPersistsDeletedAt() {
        User saved = users.saveAndFlush(newUser());
        assertThat(saved.isDeleted()).isFalse();
        Instant when = Instant.parse("2026-12-22T01:02:03Z");

        saved.markDeleted(when);
        users.saveAndFlush(saved);
        em.clear();

        // @SQLRestriction (ADR 0013) giấu bản ghi đã xóa khỏi findById, nên kiểm bằng truy vấn native có chủ đích.
        assertThat(users.findById(saved.getId())).isEmpty();
        assertThat(jdbc.queryForObject("select deleted_at from identity.users where id = ?",
                java.sql.Timestamp.class, saved.getId()).toInstant()).isEqualTo(when);
    }

    /** Phân cấp lớp cha khớp cột bảng: sự kiện chỉ có createdAt; bảng nối chỉ có deletedAt; ba bảng danh mục đủ cả ba. */
    @Test
    void hierarchyMatchesTableColumns() {
        assertThat(CreatedAtEntity.class).isAssignableFrom(SecurityEvent.class);
        assertThat(AuditableEntity.class.isAssignableFrom(SecurityEvent.class)).isFalse();
        assertThat(SoftDeletableEntity.class.isAssignableFrom(SecurityEvent.class)).isFalse();

        for (Class<?> join : List.of(UserRole.class, RolePermission.class)) {
            assertThat(SoftDeletableEntity.class).isAssignableFrom(join);
            assertThat(CreatedAtEntity.class.isAssignableFrom(join)).isFalse();
        }
        for (Class<?> catalog : List.of(User.class, Role.class, Permission.class)) {
            assertThat(SoftDeletableAuditableEntity.class).isAssignableFrom(catalog);
        }
    }

    /** Mỗi entity ánh xạ đúng và đủ các cột của bảng (không thừa, không thiếu) - không thêm cột ngoài tài liệu. */
    @Test
    void everyEntityMapsExactlyTheColumnsOfItsTable() {
        assertThat(mappedColumns(User.class)).isEqualTo(tableColumns("users"));
        assertThat(mappedColumns(Role.class)).isEqualTo(tableColumns("roles"));
        assertThat(mappedColumns(Permission.class)).isEqualTo(tableColumns("permissions"));
        assertThat(mappedColumns(UserRole.class)).isEqualTo(tableColumns("user_roles"));
        assertThat(mappedColumns(RolePermission.class)).isEqualTo(tableColumns("role_permissions"));
        assertThat(mappedColumns(SecurityEvent.class)).isEqualTo(tableColumns("user_security_events"));
        assertThat(mappedColumns(RefreshToken.class)).isEqualTo(tableColumns("refresh_tokens"));
        assertThat(SoftDeletableEntity.class.isAssignableFrom(RefreshToken.class)).isFalse();
    }

    /** Sự kiện được đặt createdAt khi lưu và Hibernate khởi động được với ddl-auto=validate. */
    @Test
    void securityEventGetsCreatedAtOnSave() {
        SecurityEvent event = em.persistFlushFind(SecurityEvent.builder()
                .eventType(SecurityEventType.LOGIN_SUCCESS).result(SecurityEventResult.SUCCESS).build());

        assertThat(event.getCreatedAt()).isNotNull();
    }
}
