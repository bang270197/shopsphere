package com.shopsphere.identity.service;

import com.shopsphere.common.captcha.CaptchaAnswerGenerator;
import com.shopsphere.common.captcha.CaptchaChallenge;
import com.shopsphere.common.captcha.CaptchaHasher;
import com.shopsphere.common.captcha.CaptchaImageRenderer;
import com.shopsphere.common.captcha.CaptchaStore;
import com.shopsphere.common.captcha.CaptchaStoreException;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.error.ApiException;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.identity.dto.CaptchaResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;

/**
 * Sinh và xác thực CAPTCHA (ticket 0035, ADR 0023). Sinh: đáp án ngẫu nhiên → {@code captchaId} UUID → ảnh PNG → HMAC →
 * lưu → chỉ khi lưu thành công mới trả ảnh. Xác thực: lấy-và-xóa challenge nguyên tử (đúng hay sai đều tiêu thụ), rồi mới
 * so hạn và HMAC. Mọi lý do sai (không có, hết hạn, đã dùng, sai đáp án) cùng một lỗi {@code CAPTCHA_INVALID}. Lỗi kho →
 * {@code SERVICE_UNAVAILABLE}. Không bao giờ log đáp án, HMAC hay secret; không phải {@code @Transactional} (không đụng DB).
 */
@Log4j2
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class CaptchaService {

    CaptchaAnswerGenerator answerGenerator;
    CaptchaImageRenderer renderer;
    CaptchaHasher hasher;
    CaptchaStore store;
    AppProperties props;
    Clock clock;

    /**
     * Tạo một challenge mới.
     *
     * @return {@code captchaId}, ảnh Data URI và thời hạn (giây)
     * @throws ApiException {@code SERVICE_UNAVAILABLE} (503) khi không lưu được challenge (kho đầy hoặc lỗi)
     */
    public CaptchaResponse generate() {
        String answer = answerGenerator.next();
        UUID id = UUID.randomUUID();
        byte[] png = renderer.renderPng(answer);
        int ttlSeconds = props.captcha().ttlSeconds();
        CaptchaChallenge challenge = new CaptchaChallenge(id, hasher.hash(id, answer),
                clock.instant().plusSeconds(ttlSeconds));
        try {
            store.save(challenge);
        } catch (CaptchaStoreException e) {
            log.error("Không lưu được challenge CAPTCHA: {}", e.getMessage());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
        log.debug("Đã sinh CAPTCHA mới");
        return new CaptchaResponse(id, CaptchaResponse.DATA_URI_PREFIX + Base64.getEncoder().encodeToString(png),
                ttlSeconds);
    }

    /**
     * Xác thực và tiêu thụ một challenge. Challenge bị lấy khỏi kho ngay khi có lần xác thực hợp lệ về định dạng, dù đáp
     * án đúng hay sai; hai lời gọi đồng thời cùng challenge đúng thì tối đa một lời gọi thành công.
     *
     * @param captchaId     chuỗi UUID client gửi (có thể null)
     * @param captchaAnswer đáp án client gửi (có thể null), không phân biệt hoa/thường
     * @throws ApiException {@code CAPTCHA_REQUIRED} (thiếu/rỗng/không phải UUID, chưa tiêu thụ gì), {@code CAPTCHA_INVALID}
     *                      (không có, hết hạn, đã dùng hoặc sai) hoặc {@code SERVICE_UNAVAILABLE} (lỗi kho)
     */
    public void verifyAndConsume(String captchaId, String captchaAnswer) {
        UUID id = parseId(captchaId);
        if (captchaAnswer == null || captchaAnswer.isBlank()) {
            throw new ApiException(ErrorCode.CAPTCHA_REQUIRED);
        }
        Optional<CaptchaChallenge> taken;
        try {
            taken = store.take(id);
        } catch (CaptchaStoreException e) {
            log.error("Không đọc được kho CAPTCHA: {}", e.getMessage());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
        if (taken.isEmpty()) {
            log.warn("CAPTCHA không hợp lệ: lý do=NOT_FOUND");
            throw new ApiException(ErrorCode.CAPTCHA_INVALID);
        }
        CaptchaChallenge challenge = taken.get();
        Instant now = clock.instant();
        if (!challenge.expiresAt().isAfter(now)) {
            log.warn("CAPTCHA không hợp lệ: lý do=EXPIRED");
            throw new ApiException(ErrorCode.CAPTCHA_INVALID);
        }
        if (!hasher.matches(challenge.answerHmac(), id, captchaAnswer)) {
            log.warn("CAPTCHA không hợp lệ: lý do=MISMATCH");
            throw new ApiException(ErrorCode.CAPTCHA_INVALID);
        }
    }

    /** Đọc {@code captchaId}: thiếu, rỗng hoặc không phải UUID là {@code CAPTCHA_REQUIRED}. */
    private static UUID parseId(String captchaId) {
        if (captchaId == null || captchaId.isBlank()) {
            throw new ApiException(ErrorCode.CAPTCHA_REQUIRED);
        }
        try {
            return UUID.fromString(captchaId.strip());
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.CAPTCHA_REQUIRED);
        }
    }
}
