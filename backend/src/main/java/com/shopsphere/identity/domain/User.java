package com.shopsphere.identity.domain;

import com.shopsphere.common.persistence.SoftDeletableAuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.hibernate.annotations.SQLRestriction;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import lombok.ToString;

/**
 * Tài khoản đăng nhập kèm hồ sơ khách (bảng {@code identity.users}); khách hàng và nhân viên phân biệt bằng vai trò.
 * Họ tên, số điện thoại, giới tính, ngày sinh nằm ngay trong bảng này theo ADR 0011 (không có module {@code customer}).
 * Không giữ quan hệ JPA tới vai trò: truy vấn vai trò đi qua {@code UserRoleRepository} để tránh nạp thừa.
 * <p>
 * Không có setter rời: mọi thay đổi đi qua method nghiệp vụ bên dưới để quy tắc khóa, trạng thái và mật khẩu
 * nằm ở một chỗ. Entity không chuẩn hóa dữ liệu vào (cắt khoảng trắng, chữ thường email): việc đó thuộc service đăng ký.
 * Thời điểm hiện tại luôn do người gọi truyền vào để kiểm thử được với {@link Instant} cố định.
 * <p>
 * Hai nguồn khóa, cùng dùng {@code status = LOCKED}: đăng nhập sai đủ ngưỡng ({@link #recordFailedAttempt}) đặt
 * {@code status = LOCKED} kèm {@code lockedUntil} (tự mở lười khi hết hạn qua {@link #unlockIfExpired}, ADR 0019);
 * ADMIN khóa thủ công ({@link #lock()}) đặt {@code LOCKED} không có {@code lockedUntil} và chỉ {@link #activate()}
 * mới mở. Mọi user {@code LOCKED} đều bị {@code 403 ACCOUNT_NOT_ACTIVE} ở {@code /me} và đổi mật khẩu.
 * API cũ {@link #recordLoginFailure} (ACTIVE + {@code lockedUntil}) không còn được đường đăng nhập dùng.
 * {@code toString()} chỉ in id, username, email và trạng thái; không in {@code passwordHash}, {@code phone}, {@code fullName}.
 */
@Entity
@Table(schema = "identity", name = "users")
@SQLRestriction("deleted_at IS NULL")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@ToString(onlyExplicitlyIncluded = true, callSuper = true)
public class User extends SoftDeletableAuditableEntity {

    /** Tên đăng nhập (tối đa 50); duy nhất không phân biệt hoa/thường và không bao giờ tái dùng, kể cả sau xóa mềm (ADR 0015). */
    @Column(nullable = false, length = 50)
    @ToString.Include
    private String username;

    /** Email; duy nhất không phân biệt hoa/thường và không bao giờ tái dùng, kể cả sau xóa mềm (ADR 0015). */
    @Column(nullable = false)
    @ToString.Include
    private String email;

    /** Bản băm mật khẩu; tuyệt đối không đưa ra response hay log (không nằm trong {@code toString()}). */
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    /** Họ và tên đầy đủ (dữ liệu cá nhân, không đưa vào log). */
    @Column(name = "full_name", nullable = false)
    private String fullName;

    /** Số điện thoại 10 chữ số bắt đầu bằng 0 (DB check {@code ck_users_phone}); không unique. */
    @Column(nullable = false)
    private String phone;

    /** Giới tính; null nếu chưa khai báo. */
    @Enumerated(EnumType.STRING)
    @Column
    private Gender gender;

    /** Ngày sinh; null nếu chưa khai báo. */
    @Column(name = "birth_date")
    private LocalDate birthDate;

    /** Trạng thái tài khoản; lưu bằng chuỗi (STRING). Đổi qua {@link #disable()}, {@link #lock()}, {@link #activate()}. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ToString.Include
    private UserStatus status = UserStatus.ACTIVE;

    /** Số lần đăng nhập sai liên tiếp, dùng cho chính sách khóa tạm. */
    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;

    /** Thời điểm hết khóa tạm, null nếu không bị khóa tạm. */
    @Column(name = "locked_until")
    private Instant lockedUntil;

    /** Thời điểm đổi mật khẩu gần nhất. */
    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    /** Thời điểm đăng nhập thành công gần nhất. */
    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /**
     * Tạo tài khoản mới ở trạng thái {@code ACTIVE}. {@code passwordHash} là bản băm đã tính sẵn (entity không băm).
     * {@code gender} và {@code birthDate} đặt sau bằng {@link #updateProfile}.
     */
    public User(@NonNull String username, @NonNull String email, @NonNull String passwordHash,
            @NonNull String fullName, @NonNull String phone) {
        this.username = username;
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.phone = phone;
    }

    /** Cập nhật hồ sơ; họ tên và số điện thoại bắt buộc, giới tính và ngày sinh được phép null (xóa khai báo). */
    public void updateProfile(@NonNull String fullName, @NonNull String phone, Gender gender, LocalDate birthDate) {
        this.fullName = fullName;
        this.phone = phone;
        this.gender = gender;
        this.birthDate = birthDate;
    }

    /** Ghi nhận đăng nhập thành công: lưu mốc, xóa bộ đếm sai và khóa tạm. */
    public void recordLoginSuccess(@NonNull Instant now) {
        this.lastLoginAt = now;
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
    }

    /**
     * Ghi nhận một lần đăng nhập sai. Khi bộ đếm đạt hoặc vượt {@code maxAttempts} thì khóa tạm đến
     * {@code now + lockFor} và đưa bộ đếm về 0; {@code status} không đổi.
     *
     * @return {@code true} nếu lần sai này vừa khiến tài khoản bị khóa tạm, ngược lại {@code false}
     * @throws IllegalArgumentException nếu {@code maxAttempts <= 0} hoặc {@code lockFor} không dương (trạng thái không đổi)
     */
    public boolean recordLoginFailure(@NonNull Instant now, int maxAttempts, @NonNull Duration lockFor) {
        if (maxAttempts <= 0) {
            throw new IllegalArgumentException("maxAttempts phải lớn hơn 0");
        }
        if (lockFor.isZero() || lockFor.isNegative()) {
            throw new IllegalArgumentException("lockFor phải là khoảng thời gian dương");
        }
        failedLoginAttempts++;
        if (failedLoginAttempts >= maxAttempts) {
            lockedUntil = now.plus(lockFor);
            failedLoginAttempts = 0;
            return true;
        }
        return false;
    }

    /**
     * Ghi nhận một lần đăng nhập sai theo chính sách của API đăng nhập (ADR 0019 điểm 2): tăng bộ đếm; khi chạm
     * {@code maxAttempts} thì chuyển {@code LOCKED}, đặt {@code lockedUntil = now + lockFor} và <b>giữ</b> bộ đếm ở mức
     * ngưỡng (bộ đếm chỉ về 0 khi mở khóa). Khác {@link #recordLoginFailure}, giữ nguyên để tương thích. Người gọi chỉ
     * gọi khi tài khoản đang {@code ACTIVE} và không trong thời gian khóa.
     *
     * @return {@code true} nếu lần sai này vừa khiến tài khoản bị khóa
     * @throws IllegalArgumentException nếu {@code maxAttempts <= 0} hoặc {@code lockFor} không dương (trạng thái không đổi)
     */
    public boolean recordFailedAttempt(@NonNull Instant now, int maxAttempts, @NonNull Duration lockFor) {
        if (maxAttempts <= 0) {
            throw new IllegalArgumentException("maxAttempts phải lớn hơn 0");
        }
        if (lockFor.isZero() || lockFor.isNegative()) {
            throw new IllegalArgumentException("lockFor phải là khoảng thời gian dương");
        }
        failedLoginAttempts++;
        if (failedLoginAttempts >= maxAttempts) {
            status = UserStatus.LOCKED;
            lockedUntil = now.plus(lockFor);
            return true;
        }
        return false;
    }

    /**
     * Mở khóa lười (lazy) khi đã quá hạn khóa: có {@code lockedUntil <= now} và không phải {@code DISABLED} thì về
     * {@code ACTIVE}, bộ đếm 0, xóa mốc khóa. Đúng tại mốc coi là hết khóa. Khóa tay của ADMIN (không có
     * {@code lockedUntil}) và {@code DISABLED} không bao giờ tự mở.
     *
     * @return {@code true} nếu vừa mở khóa (mỗi lần khóa chỉ trả {@code true} một lần)
     */
    public boolean unlockIfExpired(@NonNull Instant now) {
        if (status == UserStatus.DISABLED || lockedUntil == null || lockedUntil.isAfter(now)) {
            return false;
        }
        activate();
        return true;
    }

    /** Đang bị khóa không cho đăng nhập: {@code status = LOCKED} (kể cả khóa tay) hoặc còn trong thời gian khóa tạm. */
    public boolean isLockedOut(@NonNull Instant now) {
        return status == UserStatus.LOCKED || isTemporarilyLocked(now);
    }

    /**
     * Đổi bản băm mật khẩu (không được rỗng hay chỉ có khoảng trắng), ghi mốc đổi và đặt lại bộ đếm đăng nhập sai về 0
     * (ticket 0034, ADR 0022). Không đổi {@code lockedUntil} và {@code status}.
     */
    public void changePassword(@NonNull String newPasswordHash, @NonNull Instant now) {
        if (newPasswordHash.isBlank()) {
            throw new IllegalArgumentException("Bản băm mật khẩu không được rỗng");
        }
        this.passwordHash = newPasswordHash;
        this.passwordChangedAt = now;
        this.failedLoginAttempts = 0;
    }

    /**
     * Đổi tên đăng nhập (ticket 0040). Entity không chuẩn hóa và không kiểm trùng: service đã cắt khoảng trắng, kiểm định
     * dạng và độ duy nhất (chỉ mục {@code ux_users_username_lower} là chốt cuối). Không được rỗng.
     */
    public void changeUsername(@NonNull String newUsername) {
        if (newUsername.isBlank()) {
            throw new IllegalArgumentException("Tên đăng nhập không được rỗng");
        }
        this.username = newUsername;
    }

    /** Đổi email (ticket 0040); cùng nguyên tắc với {@link #changeUsername}: chuẩn hóa và kiểm trùng thuộc service. */
    public void changeEmail(@NonNull String newEmail) {
        if (newEmail.isBlank()) {
            throw new IllegalArgumentException("Email không được rỗng");
        }
        this.email = newEmail;
    }

    /** Vô hiệu hóa tài khoản ({@code DISABLED}). */
    public void disable() {
        this.status = UserStatus.DISABLED;
    }

    /**
     * ADMIN khóa thủ công tài khoản ({@code LOCKED}); khác với khóa tạm do đăng nhập sai. Luôn xóa {@code lockedUntil}
     * (ticket 0040, ADR 0026) để khóa tay không bao giờ tự mở khi mốc cũ còn sót lại; bộ đếm sai giữ nguyên.
     */
    public void lock() {
        this.status = UserStatus.LOCKED;
        this.lockedUntil = null;
    }

    /** Kích hoạt hoặc mở khóa: {@code ACTIVE}, xóa khóa tạm và bộ đếm đăng nhập sai. */
    public void activate() {
        this.status = UserStatus.ACTIVE;
        this.lockedUntil = null;
        this.failedLoginAttempts = 0;
    }

    /** Đang trong thời gian khóa tạm hay không; đúng mốc {@code lockedUntil} coi như đã hết khóa. */
    public boolean isTemporarilyLocked(@NonNull Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Có được đăng nhập hay không: chưa xóa mềm, status {@code ACTIVE} và không trong thời gian khóa tạm. */
    public boolean canLogin(@NonNull Instant now) {
        return !isDeleted() && status == UserStatus.ACTIVE && !isTemporarilyLocked(now);
    }
}
