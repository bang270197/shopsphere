package com.shopsphere.identity.service;

import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.repository.UserRepository;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Component;

/**
 * Bảo vệ bất biến "luôn còn ít nhất một ADMIN đang hoạt động" (ticket 0040, ADR 0026 điểm 9, ADR 0013 nguyên tắc 2). Dùng
 * khóa advisory <b>theo transaction</b> chung: mọi thao tác có thể làm giảm số ADMIN hoạt động (khóa, vô hiệu hóa; sau này
 * gỡ vai trò ADMIN, xóa mềm) phải gọi {@link #requireAnotherActiveAdmin} trong transaction của mình <b>trước khi ghi</b>.
 * Khóa tuần tự hóa các thao tác đó, và vì đếm diễn ra sau khi giành khóa (READ COMMITTED) nên thấy kết quả đã commit của
 * thao tác trước: hai ADMIN cùng khóa nhau thì chỉ một bên thắng, bên kia thấy 0 ADMIN còn lại và nhận 409.
 * <p>
 * Thứ tự khóa bắt buộc để không deadlock: khóa dòng user đích ({@code FOR UPDATE}) <b>trước</b>, khóa advisory sau, và
 * không khóa thêm dòng user nào sau khi đã giữ khóa advisory.
 */
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class LastAdminGuard {

    /** Khóa advisory dùng chung cho bất biến ADMIN cuối (số cố định, không đổi giữa các lần phát hành). */
    public static final long LOCK_KEY = 0x5348_4F50_4144_4D4EL;

    UserRepository users;

    /**
     * Khóa bất biến rồi kiểm còn ADMIN hoạt động nào khác {@code targetId} không.
     *
     * @param targetId user (đang là ADMIN hoạt động) sắp bị đưa ra khỏi trạng thái hoạt động
     * @throws ApiException {@code LAST_ACTIVE_ADMIN_PROTECTED} (409) nếu không còn ADMIN hoạt động nào khác
     */
    public void requireAnotherActiveAdmin(UUID targetId) {
        users.lockAdminInvariant(LOCK_KEY);
        if (users.countActiveAdminsExcluding(targetId) == 0) {
            throw new ApiException(ErrorCode.LAST_ACTIVE_ADMIN_PROTECTED);
        }
    }
}
