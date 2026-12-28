package com.shopsphere.common.captcha;

import com.shopsphere.common.config.AppProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;

/**
 * Kho challenge trong bộ nhớ cho MVP một instance (ADR 0023 điểm 4): mất khi khởi động lại, không chia sẻ giữa nhiều
 * instance. {@link #take} dựa trên {@link ConcurrentHashMap#remove(Object)} nên nguyên tử. {@link #save} đồng bộ để kiểm
 * trần kích thước chính xác, dọn challenge hết hạn định kỳ (tối đa mỗi {@link #PURGE_INTERVAL}) và khi đầy; vẫn đầy thì
 * ném {@link CaptchaStoreException}.
 */
@Log4j2
@Component
public class InMemoryCaptchaStore implements CaptchaStore {

    /** Khoảng tối thiểu giữa hai lần dọn định kỳ. */
    static final Duration PURGE_INTERVAL = Duration.ofSeconds(60);

    private final ConcurrentHashMap<UUID, CaptchaChallenge> challenges = new ConcurrentHashMap<>();
    private final int maxChallenges;
    private final Clock clock;
    private Instant lastPurge;

    /** Trần lấy từ {@code app.captcha.max-challenges}; đồng hồ dùng chung của ứng dụng (test tua được). */
    public InMemoryCaptchaStore(AppProperties props, Clock clock) {
        this.maxChallenges = props.captcha().maxChallenges();
        this.clock = clock;
        this.lastPurge = clock.instant();
    }

    /** {@inheritDoc} */
    @Override
    public synchronized void save(CaptchaChallenge challenge) {
        Instant now = clock.instant();
        if (challenges.size() >= maxChallenges || Duration.between(lastPurge, now).compareTo(PURGE_INTERVAL) >= 0) {
            purgeExpired(now);
        }
        if (challenges.size() >= maxChallenges) {
            log.warn("Kho CAPTCHA đầy: số challenge đang giữ đạt trần {}", maxChallenges);
            throw new CaptchaStoreException("Kho CAPTCHA đầy");
        }
        challenges.put(challenge.id(), challenge);
    }

    /** {@inheritDoc} */
    @Override
    public Optional<CaptchaChallenge> take(UUID id) {
        return Optional.ofNullable(challenges.remove(id));
    }

    /** Số challenge đang giữ (để test và chẩn đoán). */
    public int size() {
        return challenges.size();
    }

    /** Xóa mọi challenge đã hết hạn (tại đúng mốc hết hạn cũng coi là hết hạn). */
    private void purgeExpired(Instant now) {
        challenges.values().removeIf(c -> !c.expiresAt().isAfter(now));
        lastPurge = now;
    }
}
