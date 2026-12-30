package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.Gender;
import com.shopsphere.identity.domain.PermissionCode;
import com.shopsphere.identity.domain.SecurityEvent;
import com.shopsphere.identity.domain.SecurityEventResult;
import com.shopsphere.identity.domain.SecurityEventType;
import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import com.shopsphere.identity.repository.SecurityEventRepository;
import com.shopsphere.identity.repository.UserRepository;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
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
 * Chứng minh các enum của module identity khớp với DB: lưu bằng chuỗi (TC-32), seed và check constraint khớp
 * giá trị enum (TC-33), mã ổn định của {@link PermissionCode} và {@link SystemRole} (TC-34, phần hành vi; Javadoc kiểm bằng rà soát).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class IdentityEnumTest {

    private static final Pattern LITERAL = Pattern.compile("'([A-Z_]+)'");

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    UserRepository users;

    @Autowired
    SecurityEventRepository events;

    @Autowired
    TestEntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    /** Các giá trị chuỗi (nằm trong dấu nháy) mà một check constraint cho phép. */
    private Set<String> allowedValues(String constraintName) {
        String definition = jdbc.queryForObject(
                "select pg_get_constraintdef(oid) from pg_constraint "
                        + "where conname = ? and connamespace = 'identity'::regnamespace",
                String.class, constraintName);
        Matcher matcher = LITERAL.matcher(definition);
        Set<String> values = new java.util.HashSet<>();
        while (matcher.find()) {
            values.add(matcher.group(1));
        }
        return values;
    }

    /** Tên của mọi giá trị một enum, dưới dạng tập chuỗi. */
    private static <E extends Enum<E>> Set<String> names(Class<E> type) {
        return Arrays.stream(type.getEnumConstants()).map(Enum::name).collect(Collectors.toSet());
    }

    /** TC-32: status, result, eventType được lưu bằng chuỗi (STRING), không phải số thứ tự. */
    @Test
    void enumsArePersistedAsStrings() {
        User user = users.saveAndFlush(new User("alice", "a@x.com", "x", "Alice", "0912345678"));
        user.disable();
        users.saveAndFlush(user);
        SecurityEvent event = events.saveAndFlush(SecurityEvent.builder().userId(user.getId())
                .eventType(SecurityEventType.LOGIN_FAILED).result(SecurityEventResult.FAILURE).build());
        em.clear();

        assertThat(jdbc.queryForObject("select status from identity.users where id = ?", String.class, user.getId()))
                .isEqualTo("DISABLED");
        Map<String, Object> row = jdbc.queryForMap(
                "select event_type, result from identity.user_security_events where id = ?", event.getId());
        assertThat(row).containsEntry("event_type", "LOGIN_FAILED").containsEntry("result", "FAILURE");
    }

    /** TC-33: mỗi PermissionCode có đúng một dòng seed với đúng code, resource, action và không thừa dòng nào. */
    @Test
    void everyPermissionCodeHasExactlyOneSeedRow() {
        for (PermissionCode code : PermissionCode.values()) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "select resource, action from identity.permissions where code = ?", code.getCode());
            assertThat(rows).as(code.getCode()).hasSize(1);
            assertThat(rows.get(0)).containsEntry("resource", code.getResource())
                    .containsEntry("action", code.getAction());
        }
        assertThat(jdbc.queryForObject("select count(*) from identity.permissions", Integer.class))
                .isEqualTo(PermissionCode.values().length);
    }

    /** TC-33: mỗi SystemRole có đúng một dòng seed và là vai trò hệ thống. */
    @Test
    void everySystemRoleHasExactlyOneSeedRow() {
        for (SystemRole role : SystemRole.values()) {
            assertThat(jdbc.queryForObject(
                    "select count(*) from identity.roles where code = ? and is_system = true", Integer.class,
                    role.getCode())).as(role.name()).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject("select count(*) from identity.roles", Integer.class))
                .isEqualTo(SystemRole.values().length);
    }

    /** TC-33: check constraint của status/result chấp nhận đúng tập giá trị enum (không hơn, không kém). */
    @Test
    void checkConstraintsAllowExactlyTheEnumValues() {
        assertThat(allowedValues("ck_users_status")).isEqualTo(names(UserStatus.class));
        assertThat(allowedValues("ck_user_security_events_result")).isEqualTo(names(SecurityEventResult.class));
    }

    /** TC-33: mọi giá trị UserStatus và SecurityEventResult ghi được xuống DB. */
    @Test
    void databaseAcceptsEveryStatusAndResultValue() {
        for (UserStatus status : UserStatus.values()) {
            jdbc.update("insert into identity.users (username, email, password_hash, full_name, phone, status) values (?, ?, 'x', 'A', '0912345678', ?)",
                    "u_" + status, status + "@x.com", status.name());
        }
        for (SecurityEventResult result : SecurityEventResult.values()) {
            jdbc.update("insert into identity.user_security_events (event_type, result) values ('LOGIN_SUCCESS', ?)",
                    result.name());
        }
        assertThat(jdbc.queryForObject("select count(*) from identity.users", Integer.class))
                .isEqualTo(UserStatus.values().length);
    }

    /** TC-08 (0026, 0040): SecurityEventType có đúng 24 giá trị (10 của v1.0, USER_REGISTERED, 11 của ADR 0013 và USERNAME_CHANGED, EMAIL_CHANGED của ADR 0026). */
    @Test
    void securityEventTypeHasTwentyFourValues() {
        assertThat(names(SecurityEventType.class)).hasSize(24).containsExactlyInAnyOrder(
                "LOGIN_SUCCESS", "LOGIN_FAILED", "LOGOUT", "PASSWORD_CHANGED", "PASSWORD_RESET", "ACCOUNT_LOCKED",
                "ACCOUNT_UNLOCKED", "ACCOUNT_DISABLED", "ROLE_ASSIGNED", "ROLE_REVOKED", "USER_REGISTERED",
                "ADMIN_BOOTSTRAPPED", "ACCOUNT_ACTIVATED", "ACCOUNT_DELETED", "ROLE_CREATED", "ROLE_UPDATED",
                "ROLE_DELETED", "ROLE_PERMISSION_GRANTED", "ROLE_PERMISSION_REVOKED", "ACCESS_DENIED",
                "TOKEN_REFRESHED", "TOKEN_REUSE_DETECTED", "USERNAME_CHANGED", "EMAIL_CHANGED");
    }

    /** TC-20 (0027): giá trị cũ REGISTERED đã đổi tên thành USER_REGISTERED, không còn tồn tại. */
    @Test
    void registeredWasRenamedToUserRegistered() {
        assertThat(names(SecurityEventType.class)).contains("USER_REGISTERED").doesNotContain("REGISTERED");
    }

    /** TC-08 (0026): mọi giá trị SecurityEventType lưu được và cột chứa đúng tên enum (STRING, DB không check). */
    @Test
    void everyEventTypeIsPersistedByName() {
        for (SecurityEventType type : SecurityEventType.values()) {
            SecurityEvent event = events.saveAndFlush(SecurityEvent.builder()
                    .eventType(type).result(SecurityEventResult.SUCCESS).build());
            em.clear();
            assertThat(jdbc.queryForObject("select event_type from identity.user_security_events where id = ?",
                    String.class, event.getId())).isEqualTo(type.name());
        }
    }

    /** TC-08 (0025): Gender có 3 giá trị và được lưu bằng chuỗi. */
    @Test
    void genderIsPersistedAsString() {
        assertThat(Gender.values()).hasSize(3);
        User user = new User("alice", "a@x.com", "x", "Alice", "0912345678");
        user.updateProfile("Alice", "0912345678", Gender.FEMALE, null);
        users.saveAndFlush(user);
        em.clear();

        assertThat(jdbc.queryForObject("select gender from identity.users where id = ?", String.class, user.getId()))
                .isEqualTo("FEMALE");
        assertThat(users.findById(user.getId()).orElseThrow().getGender()).isEqualTo(Gender.FEMALE);
    }

    /** TC-10 (0025): check constraint gender chấp nhận đúng tập giá trị của Gender. */
    @Test
    void genderCheckConstraintMatchesEnum() {
        assertThat(allowedValues("ck_users_gender")).isEqualTo(names(Gender.class));
    }

    /** TC-34 (0042, 0043): PermissionCode có 14 mã, getCode() là resource:action ổn định và không phụ thuộc name(). */
    @Test
    void permissionCodeIsStableResourceColonAction() {
        assertThat(PermissionCode.values()).hasSize(14);
        for (PermissionCode code : PermissionCode.values()) {
            assertThat(code.getCode()).isEqualTo(code.getResource() + ":" + code.getAction());
            assertThat(code.getCode()).isNotEqualTo(code.name());
        }
        assertThat(PermissionCode.ORDER_READ_OWN.getCode()).isEqualTo("order:read_own");
        assertThat(PermissionCode.PERMISSION_MANAGE.getCode()).isEqualTo("permission:manage");
        assertThat(PermissionCode.USER_DELETE.getCode()).isEqualTo("user:delete");
        assertThat(PermissionCode.fromCode("user:delete")).contains(PermissionCode.USER_DELETE);
        assertThat(PermissionCode.ROLE_READ.getCode()).isEqualTo("role:read");
        assertThat(PermissionCode.fromCode("role:read")).contains(PermissionCode.ROLE_READ);
        assertThat(PermissionCode.ROLE_READ.isAdminOnly()).isFalse();
        assertThat(PermissionCode.fromCode("product:read")).contains(PermissionCode.PRODUCT_READ);
        assertThat(PermissionCode.fromCode("nope")).isEmpty();
        assertThat(PermissionCode.PRODUCT_READ.matches("product:read")).isTrue();
        assertThat(PermissionCode.PRODUCT_READ.matches("product:manage")).isFalse();
    }

    /** TC-34: SystemRole có 3 vai trò, getCode() là mã lưu trong DB. */
    @Test
    void systemRoleCodesAreStable() {
        assertThat(Arrays.stream(SystemRole.values()).map(SystemRole::getCode).toList())
                .containsExactlyInAnyOrder("CUSTOMER", "STAFF", "ADMIN");
        assertThat(SystemRole.fromCode("ADMIN")).contains(SystemRole.ADMIN);
        assertThat(SystemRole.fromCode("ROOT")).isEmpty();
        assertThat(SystemRole.STAFF.matches("STAFF")).isTrue();
    }
}
