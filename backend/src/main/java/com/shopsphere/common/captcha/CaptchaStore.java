package com.shopsphere.common.captcha;

import java.util.Optional;
import java.util.UUID;

/**
 * Kho challenge CAPTCHA. Tách interface để sau này thay bản in-memory bằng Redis mà không đụng service (ADR 0023 điểm 4).
 * Hợp đồng: {@link #take} là thao tác lấy-và-xóa nguyên tử, nên một challenge chỉ tới tay tối đa một người gọi.
 */
public interface CaptchaStore {

    /**
     * Lưu challenge mới.
     *
     * @throws CaptchaStoreException khi kho đầy (sau khi đã dọn challenge hết hạn) hoặc lỗi hạ tầng
     */
    void save(CaptchaChallenge challenge);

    /** Lấy và xóa challenge theo id trong một bước nguyên tử; rỗng nếu không có (chưa từng có, đã dùng, đã dọn). */
    Optional<CaptchaChallenge> take(UUID id);
}
