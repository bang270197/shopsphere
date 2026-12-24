package com.shopsphere.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopsphere.ShopSphereApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * TC-35 (ticket 0031): khởi động ứng dụng thật ở profile không phải test với {@code JWT_SECRET} thiếu, rỗng hoặc ngắn
 * thì <b>không khởi động</b> (lỗi xảy ra ở {@code EnvironmentPostProcessor}, trước khi mở kết nối DB nên không cần
 * Postgres). Thông báo lỗi không chứa giá trị secret.
 */
class JwtSecretStartupTest {

    /** Cố khởi động ứng dụng ở profile {@code dev} với secret cho trước (null = không đặt). */
    private static void start(String secret) {
        SpringApplicationBuilder builder = new SpringApplicationBuilder(ShopSphereApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("dev")
                .properties("spring.main.banner-mode=off");
        // Đối số dòng lệnh có độ ưu tiên cao nhất nên thắng giá trị mặc định trong application-dev.yml.
        builder.run("--app.jwt.secret=" + (secret == null ? "" : secret)).close();
    }

    /** Secret rỗng → không khởi động, nêu tên biến JWT_SECRET. */
    @Test
    void emptySecretPreventsStartup() {
        assertThatThrownBy(() -> start(null)).hasStackTraceContaining("JWT_SECRET");
    }

    /** Secret ngắn (31 byte) → không khởi động; thông báo không in secret. */
    @Test
    void shortSecretPreventsStartup() {
        String shortSecret = "s".repeat(31);
        assertThatThrownBy(() -> start(shortSecret)).hasStackTraceContaining("JWT_SECRET")
                .satisfies(e -> assertThat(stack(e)).doesNotContain(shortSecret));
    }

    /** Toàn bộ chuỗi nguyên nhân của exception dưới dạng văn bản. */
    private static String stack(Throwable t) {
        StringBuilder sb = new StringBuilder();
        for (Throwable c = t; c != null; c = c.getCause()) {
            sb.append(c.getClass().getName()).append(": ").append(c.getMessage()).append('\n');
        }
        return sb.toString();
    }
}
