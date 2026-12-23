package com.shopsphere.common.config;

import com.shopsphere.common.api.ApiVersion;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Gắn tiền tố {@code /api/v<n>} cho mọi {@code @RestController} theo {@link ApiVersion} của lớp (ADR 0017, thay một phần
 * ADR 0015): controller không có annotation là phiên bản 1. Controller khai báo đường dẫn KHÔNG có tiền tố (ví dụ
 * {@code @RequestMapping("/products")}). Actuator không bị ảnh hưởng.
 */
@Configuration
public class ApiPrefixConfig implements WebMvcConfigurer {

    /** Phần đầu chung của tiền tố; phiên bản nối vào sau, ví dụ {@code /api/v1}. */
    public static final String API_BASE = "/api/v";

    private final List<Integer> versions;

    /** Lấy danh sách phiên bản từ bean thay thế nếu có (test), mặc định {@link ApiVersion#SUPPORTED_VERSIONS}. */
    public ApiPrefixConfig(ObjectProvider<SupportedApiVersions> override) {
        SupportedApiVersions custom = override.getIfAvailable();
        this.versions = custom == null ? ApiVersion.SUPPORTED_VERSIONS : custom.values();
    }

    /** Đăng ký một tiền tố cho mỗi phiên bản được hỗ trợ, chọn controller theo giá trị {@link ApiVersion}. */
    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        for (int version : versions) {
            configurer.addPathPrefix(API_BASE + version,
                    type -> type.isAnnotationPresent(RestController.class) && versionOf(type) == version);
        }
    }

    /** Phiên bản của lớp controller: giá trị {@link ApiVersion} hoặc mặc định khi không có annotation. */
    static int versionOf(Class<?> type) {
        ApiVersion annotation = AnnotatedElementUtils.findMergedAnnotation(type, ApiVersion.class);
        return annotation == null ? ApiVersion.DEFAULT_VERSION : annotation.value();
    }
}
