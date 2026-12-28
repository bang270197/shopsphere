package com.shopsphere.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.shopsphere.identity.domain.SystemRole;
import com.shopsphere.identity.domain.User;
import com.shopsphere.identity.domain.UserStatus;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Truy vấn danh sách user (ticket 0038, ADR 0024) trên Postgres 16 thật: lọc keyword/status/role, loại xóa mềm, phân
 * trang, sắp xếp ổn định và lấy vai trò gộp một truy vấn. Dữ liệu dựng bằng SQL để đặt được {@code created_at}. Mỗi test
 * chạy trong transaction được rollback. Ánh xạ UL-09..12, 14, 16..18, 20..22, 26, 28..30, 34.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Testcontainers
class UserListRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final Sort ORDER = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    private static final Instant T0 = Instant.parse("2026-12-20T08:30:00Z");

    @Autowired UserSearchRepository search;
    @Autowired RoleRepository roles;
    @Autowired JdbcTemplate jdbc;

    private UUID insert(String username, String email, String status, Instant createdAt, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.users (id, username, email, password_hash, full_name, phone, status, "
                + "created_at, deleted_at) values (?, ?, ?, 'x', 'Người Dùng', '0912345678', ?, ?, ?)", id, username,
                email, status, Timestamp.from(createdAt), deleted ? Timestamp.from(createdAt) : null);
        return id;
    }

    private UUID user(String username, Instant createdAt) {
        return insert(username, username + "@example.com", "ACTIVE", createdAt, false);
    }

    private void grant(UUID userId, SystemRole role, boolean revoked) {
        jdbc.update("insert into identity.user_roles (user_id, role_id, deleted_at) select ?, id, ? from identity.roles "
                + "where code = ? and deleted_at is null", userId, revoked ? Timestamp.from(T0) : null, role.getCode());
    }

    private Page<User> list(String keyword, UserStatus status, SystemRole role, int page, int size) {
        return search.findAll(UserSpecifications.matching(keyword, status, role), PageRequest.of(page, size, ORDER));
    }

    private static List<String> names(Page<User> page) {
        return page.getContent().stream().map(User::getUsername).toList();
    }

    /** UL-09, UL-10, UL-11: keyword khớp username hoặc email, contains, không phân biệt hoa/thường. */
    @Test
    void keywordMatchesUsernameOrEmailCaseInsensitively() {
        user("customer01", T0);
        insert("alice", "bob.smith@Corp.example.com", "ACTIVE", T0.plusSeconds(1), false);
        user("zed", T0.plusSeconds(2));

        assertThat(names(list("customer01", null, null, 0, 20))).containsExactly("customer01");
        assertThat(names(list("CUSTOMER01", null, null, 0, 20))).containsExactly("customer01");
        assertThat(names(list("ustomer0", null, null, 0, 20))).containsExactly("customer01");
        assertThat(names(list("corp.EXAMPLE", null, null, 0, 20))).containsExactly("alice");
        assertThat(names(list("example.com", null, null, 0, 20))).containsExactly("zed", "alice", "customer01");
    }

    /** UL-26: {@code _}, {@code %}, {@code \} là ký tự thường, không phải ký tự đại diện của LIKE. */
    @Test
    void likeWildcardsInKeywordAreLiteral() {
        user("a_b", T0);
        user("axb", T0.plusSeconds(1));
        user("a%b", T0.plusSeconds(2));
        user("a\\b", T0.plusSeconds(3));

        assertThat(names(list("a_b", null, null, 0, 20))).containsExactly("a_b");
        assertThat(names(list("%", null, null, 0, 20))).containsExactly("a%b");
        assertThat(names(list("_", null, null, 0, 20))).containsExactly("a_b");
        assertThat(names(list("\\", null, null, 0, 20))).containsExactly("a\\b");
        assertThat(list("%%", null, null, 0, 20).getTotalElements()).isZero();
    }

    /** UL-12, UL-34: lọc theo cột status; LOCKED đã hết locked_until vẫn xuất hiện (không tính trạng thái hiệu lực). */
    @Test
    void statusFiltersOnColumnEvenWhenLockExpired() {
        insert("act", "act@example.com", "ACTIVE", T0, false);
        UUID locked = insert("lck", "lck@example.com", "LOCKED", T0.plusSeconds(1), false);
        insert("dis", "dis@example.com", "DISABLED", T0.plusSeconds(2), false);
        jdbc.update("update identity.users set locked_until = ? where id = ?", Timestamp.from(T0.minusSeconds(3600)), locked);

        assertThat(names(list(null, UserStatus.LOCKED, null, 0, 20))).containsExactly("lck");
        assertThat(names(list(null, UserStatus.DISABLED, null, 0, 20))).containsExactly("dis");
        assertThat(names(list(null, UserStatus.ACTIVE, null, 0, 20))).containsExactly("act");
    }

    /** UL-14, UL-28: role chỉ khớp liên kết còn hiệu lực với vai trò chưa xóa mềm; user nhiều vai trò chỉ xuất hiện một lần. */
    @Test
    void roleFilterUsesOnlyEffectiveAssignments() {
        UUID admin = user("adm", T0);
        UUID staff = user("stf", T0.plusSeconds(1));
        UUID both = user("both", T0.plusSeconds(2));
        UUID revoked = user("rev", T0.plusSeconds(3));
        UUID none = user("none", T0.plusSeconds(4));
        grant(admin, SystemRole.ADMIN, false);
        grant(staff, SystemRole.STAFF, false);
        grant(both, SystemRole.STAFF, false);
        grant(both, SystemRole.CUSTOMER, false);
        grant(revoked, SystemRole.STAFF, true);

        Page<User> staffPage = list(null, null, SystemRole.STAFF, 0, 20);

        assertThat(names(staffPage)).containsExactly("both", "stf");
        assertThat(staffPage.getTotalElements()).isEqualTo(2);
        assertThat(names(list(null, null, SystemRole.CUSTOMER, 0, 20))).containsExactly("both");
        assertThat(none).isNotNull();

        // Vai trò bị xóa mềm: không khớp nữa dù liên kết user_roles còn.
        jdbc.update("update identity.roles set deleted_at = now() where code = 'ADMIN'");
        assertThat(list(null, null, SystemRole.ADMIN, 0, 20).getTotalElements()).isZero();
    }

    /** UL-16: user đã xóa mềm không bao giờ xuất hiện, kể cả khi khớp keyword và bộ lọc, và không vào totalElements. */
    @Test
    void softDeletedUsersNeverAppear() {
        user("live", T0);
        UUID gone = insert("gone", "gone@example.com", "ACTIVE", T0.plusSeconds(1), true);
        grant(gone, SystemRole.CUSTOMER, false);

        assertThat(names(list(null, null, null, 0, 20))).containsExactly("live");
        assertThat(list("gone", null, null, 0, 20).getTotalElements()).isZero();
        assertThat(list(null, UserStatus.ACTIVE, SystemRole.CUSTOMER, 0, 20).getTotalElements()).isZero();
    }

    /** UL-22: cùng created_at thì id giảm dần, thứ tự giữ nguyên giữa các trang (không trùng, không lọt). */
    @Test
    void sameCreatedAtOrdersByIdDescendingAcrossPages() {
        for (int i = 0; i < 7; i++) {
            user("same" + i, T0);
        }
        List<UUID> expected = jdbc.queryForList("select id from identity.users order by created_at desc, id desc",
                UUID.class);

        List<UUID> collected = new java.util.ArrayList<>();
        for (int page = 0; page < 3; page++) {
            list(null, null, null, page, 3).getContent().forEach(u -> collected.add(u.getId()));
        }

        assertThat(collected).containsExactlyElementsOf(expected);
        assertThat(collected).doesNotHaveDuplicates().hasSize(7);
    }

    /** created_at mới hơn đứng trước. */
    @Test
    void newerUsersComeFirst() {
        user("old", T0);
        user("mid", T0.plusSeconds(10));
        user("new", T0.plusSeconds(20));

        assertThat(names(list(null, null, null, 0, 20))).containsExactly("new", "mid", "old");
    }

    /** UL-20, UL-21, UL-29, UL-30: tổng và số trang tính sau lọc; trang vượt cuối rỗng nhưng tổng vẫn đúng. */
    @Test
    void totalsReflectFiltersAndPageBeyondLastIsEmpty() {
        for (int i = 0; i < 45; i++) {
            user(String.format("bulk%02d", i), T0.plusSeconds(i));
        }
        user("other", T0.plusSeconds(100));

        Page<User> first = list("bulk", null, null, 0, 20);
        assertThat(first.getTotalElements()).isEqualTo(45);
        assertThat(first.getTotalPages()).isEqualTo(3);
        assertThat(first.getContent()).hasSize(20);
        assertThat(list("bulk", null, null, 2, 20).getContent()).hasSize(5);

        Page<User> beyond = list("bulk", null, null, 99, 20);
        assertThat(beyond.getContent()).isEmpty();
        assertThat(beyond.getTotalElements()).isEqualTo(45);

        Page<User> none = list("khong-ai-khop", null, null, 0, 20);
        assertThat(none.getContent()).isEmpty();
        assertThat(none.getTotalElements()).isZero();
        assertThat(none.getTotalPages()).isZero();
    }

    /** UL-29: keyword + status + role áp dụng đồng thời bằng AND. */
    @Test
    void combinedFiltersAreAnded() {
        UUID a = insert("cust-a", "a@example.com", "ACTIVE", T0, false);
        UUID b = insert("cust-b", "b@example.com", "LOCKED", T0.plusSeconds(1), false);
        UUID c = insert("other-c", "c@example.com", "LOCKED", T0.plusSeconds(2), false);
        grant(a, SystemRole.CUSTOMER, false);
        grant(b, SystemRole.CUSTOMER, false);
        grant(c, SystemRole.CUSTOMER, false);

        assertThat(names(list("cust-", UserStatus.LOCKED, SystemRole.CUSTOMER, 0, 20))).containsExactly("cust-b");
        assertThat(list("cust-", UserStatus.LOCKED, SystemRole.ADMIN, 0, 20).getTotalElements()).isZero();
    }

    /** UL-17, UL-18, UL-28: vai trò của nhiều user lấy bằng một truy vấn; chỉ vai trò hiệu lực, sắp theo mã; user không vai trò vắng mặt. */
    @Test
    void effectiveRoleCodesForManyUsersInOneQuery() {
        UUID two = user("two", T0);
        UUID zero = user("zero", T0.plusSeconds(1));
        UUID revokedOnly = user("revokedonly", T0.plusSeconds(2));
        grant(two, SystemRole.STAFF, false);
        grant(two, SystemRole.CUSTOMER, false);
        grant(two, SystemRole.ADMIN, true);
        grant(revokedOnly, SystemRole.CUSTOMER, true);

        List<UserRoleCode> rows = roles.findEffectiveCodesByUserIds(List.of(two, zero, revokedOnly));

        assertThat(rows).extracting(UserRoleCode::userId).containsOnly(two);
        assertThat(rows).extracting(UserRoleCode::code).containsExactly("CUSTOMER", "STAFF");

        jdbc.update("update identity.roles set deleted_at = now() where code = 'STAFF'");
        assertThat(roles.findEffectiveCodesByUserIds(List.of(two)))
                .extracting(UserRoleCode::code).containsExactly("CUSTOMER");
    }

    /** Hàm thoát ký tự LIKE và tạo mẫu tìm: thoát {@code \}, {@code %}, {@code _}, chuyển chữ thường, bọc {@code %...%}. */
    @Test
    void likePatternEscapesAndLowercases() {
        assertThat(UserSpecifications.containsPattern("Ab_C%d\\E")).isEqualTo("%ab\\_c\\%d\\\\e%");
        assertThat(UserSpecifications.containsPattern("İ")).isEqualTo("%" + "İ".toLowerCase(java.util.Locale.ROOT) + "%");
    }
}
