package com.shopsphere.common.config;

import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * JSON chặt cho mọi endpoint (ADR 0015 điểm 4). Các cờ có sẵn nằm trong {@code application.yml}
 * ({@code allow-coercion-of-scalars}, {@code fail-on-trailing-tokens}, {@code strict-duplicate-detection},
 * {@code fail-on-unknown-properties}); riêng việc <b>không ép số/boolean thành chuỗi</b> phải khai báo ở đây vì
 * {@code ALLOW_COERCION_OF_SCALARS} của Jackson không áp dụng cho đích kiểu chuỗi (đã đo: {@code "password": 12345678}
 * vẫn qua), nên cấm bằng {@code CoercionConfig} cho {@code LogicalType.Textual}.
 */
@Configuration
public class StrictJsonConfig {

    /** Số nguyên, số thực và boolean gặp trường chuỗi bị từ chối (dẫn tới 400 {@code VALIDATION_ERROR}). */
    @Bean
    Jackson2ObjectMapperBuilderCustomizer rejectScalarToStringCoercion() {
        return builder -> builder.postConfigurer(mapper -> mapper.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail));
    }
}
