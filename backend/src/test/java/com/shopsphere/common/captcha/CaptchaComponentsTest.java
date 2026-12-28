package com.shopsphere.common.captcha;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopsphere.common.config.AppProperties;
import com.shopsphere.support.MutableClock;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Unit test các thành phần hạ tầng CAPTCHA: bộ sinh đáp án, bộ vẽ ảnh, băm HMAC và store in-memory (ticket 0035). */
class CaptchaComponentsTest {

    private static AppProperties props(String secret, int ttl, int max) {
        return new AppProperties(null, null, null, new AppProperties.Captcha(secret, ttl, max));
    }

    // ---------- bộ sinh đáp án ----------

    /** Đáp án luôn 6 ký tự thuộc bộ ký tự đã bỏ ký tự dễ nhầm (0 O 1 I L) và có độ phân tán (không trùng hàng loạt). */
    @Test
    void answersAreSixCharsFromTheUnambiguousAlphabet() {
        SecureRandomCaptchaAnswerGenerator generator = new SecureRandomCaptchaAnswerGenerator();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            String answer = generator.next();
            assertThat(answer).hasSize(6).matches("[A-HJKMNP-Z2-9]{6}");
            seen.add(answer);
        }
        assertThat(CaptchaAlphabet.CHARS).doesNotContain("0", "O", "1", "I", "L");
        assertThat(seen.size()).as("2000 đáp án gần như không trùng").isGreaterThan(1990);
    }

    // ---------- bộ vẽ ảnh ----------

    /** Ảnh là PNG hợp lệ (magic bytes, giải mã được), có kích thước dương, và chạy được ở chế độ headless. */
    @Test
    void rendererProducesDecodablePngInHeadlessMode() throws Exception {
        byte[] png = new CaptchaImageRenderer().renderPng("A7K9PX");

        assertThat(System.getProperty("java.awt.headless")).isEqualTo("true");
        assertThat(png).startsWith(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(image).isNotNull();
        assertThat(image.getWidth()).isPositive();
        assertThat(image.getHeight()).isPositive();
    }

    /** Hai lần vẽ cùng một đáp án cho ảnh khác nhau (có nhiễu ngẫu nhiên). */
    @Test
    void rendererAddsRandomNoise() {
        CaptchaImageRenderer renderer = new CaptchaImageRenderer();
        assertThat(renderer.renderPng("A7K9PX")).isNotEqualTo(renderer.renderPng("A7K9PX"));
    }

    // ---------- HMAC ----------

    /** HMAC 32 byte, khác plaintext, khác nhau giữa các challenge dù đáp án trùng, ổn định với cùng đầu vào. */
    @Test
    void hmacIsBoundToChallengeAndNeverPlaintext() {
        CaptchaHasher hasher = new CaptchaHasher(props("s".repeat(40), 300, 10));
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();

        byte[] ha = hasher.hash(a, "A7K9PX");

        assertThat(ha).hasSize(32).isNotEqualTo("A7K9PX".getBytes());
        assertThat(hasher.hash(a, "A7K9PX")).isEqualTo(ha);
        assertThat(hasher.hash(b, "A7K9PX")).isNotEqualTo(ha);
        assertThat(hasher.matches(ha, a, "a7k9px")).as("không phân biệt hoa/thường").isTrue();
        assertThat(hasher.matches(ha, a, " A7K9PX ")).as("bỏ khoảng trắng hai đầu").isTrue();
        assertThat(hasher.matches(ha, a, "A7K9PY")).isFalse();
        assertThat(hasher.matches(ha, b, "A7K9PX")).isFalse();
        assertThat(hasher.matches(ha, a, "x".repeat(500))).as("đầu vào quá dài không khớp").isFalse();
    }

    /** Khác secret thì khác HMAC; secret trống (dev/test) vẫn chạy bằng secret ngẫu nhiên mỗi lần khởi động. */
    @Test
    void secretChangesTheHmacAndBlankSecretFallsBackToRandom() {
        UUID id = UUID.randomUUID();
        byte[] one = new CaptchaHasher(props("a".repeat(40), 300, 10)).hash(id, "ABCDEF");
        byte[] two = new CaptchaHasher(props("b".repeat(40), 300, 10)).hash(id, "ABCDEF");
        assertThat(one).isNotEqualTo(two);

        byte[] r1 = new CaptchaHasher(props("", 300, 10)).hash(id, "ABCDEF");
        byte[] r2 = new CaptchaHasher(props("", 300, 10)).hash(id, "ABCDEF");
        assertThat(r1).isNotEqualTo(r2);
    }

    /** Challenge không in HMAC ra chuỗi (toString an toàn cho log). */
    @Test
    void challengeToStringDoesNotLeakHmac() {
        CaptchaChallenge c = new CaptchaChallenge(UUID.randomUUID(), new byte[] {1, 2, 3}, Instant.EPOCH);
        assertThat(c.toString()).doesNotContain("1, 2, 3").doesNotContain("[B@");
    }

    // ---------- store ----------

    private static CaptchaChallenge challenge(Instant expiresAt) {
        return new CaptchaChallenge(UUID.randomUUID(), new byte[] {1}, expiresAt);
    }

    /** take lấy và xóa: lần thứ hai không còn; id lạ thì rỗng. */
    @Test
    void takeConsumesTheChallenge() {
        MutableClock clock = new MutableClock();
        InMemoryCaptchaStore store = new InMemoryCaptchaStore(props("", 300, 10), clock);
        CaptchaChallenge c = challenge(clock.instant().plusSeconds(300));
        store.save(c);

        assertThat(store.take(c.id())).contains(c);
        assertThat(store.take(c.id())).isEmpty();
        assertThat(store.take(UUID.randomUUID())).isEmpty();
        assertThat(store.size()).isZero();
    }

    /** Đầy thì dọn challenge hết hạn trước; còn đầy thì ném CaptchaStoreException; hết hạn xong lưu lại được. */
    @Test
    void fullStorePurgesExpiredThenRejects() {
        MutableClock clock = new MutableClock();
        InMemoryCaptchaStore store = new InMemoryCaptchaStore(props("", 300, 3), clock);
        for (int i = 0; i < 3; i++) {
            store.save(challenge(clock.instant().plusSeconds(300)));
        }

        assertThatThrownBy(() -> store.save(challenge(clock.instant().plusSeconds(300))))
                .isInstanceOf(CaptchaStoreException.class);
        assertThat(store.size()).isEqualTo(3);

        clock.advance(Duration.ofSeconds(301));
        store.save(challenge(clock.instant().plusSeconds(300)));
        assertThat(store.size()).as("ba cái hết hạn đã được dọn").isEqualTo(1);
    }

    /** Challenge hết hạn được dọn định kỳ khi lưu, không chờ tới khi đầy. */
    @Test
    void expiredChallengesArePurgedPeriodically() {
        MutableClock clock = new MutableClock();
        InMemoryCaptchaStore store = new InMemoryCaptchaStore(props("", 300, 1000), clock);
        store.save(challenge(clock.instant().plusSeconds(10)));
        clock.advance(Duration.ofSeconds(120));
        store.save(challenge(clock.instant().plusSeconds(300)));
        assertThat(store.size()).isEqualTo(1);
    }

    /** 32 luồng cùng take một challenge: đúng một luồng nhận được. */
    @Test
    void concurrentTakeYieldsExactlyOneWinner() throws Exception {
        MutableClock clock = new MutableClock();
        InMemoryCaptchaStore store = new InMemoryCaptchaStore(props("", 300, 10), clock);
        CaptchaChallenge c = challenge(clock.instant().plusSeconds(300));
        store.save(c);
        int threads = 32;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Optional<CaptchaChallenge>>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Callable<Optional<CaptchaChallenge>> task = () -> {
                start.await();
                return store.take(c.id());
            };
            futures.add(pool.submit(task));
        }
        start.countDown();
        int winners = 0;
        for (Future<Optional<CaptchaChallenge>> f : futures) {
            winners += f.get().isPresent() ? 1 : 0;
        }
        pool.shutdownNow();
        assertThat(winners).isEqualTo(1);
    }
}
