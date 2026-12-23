package com.shopsphere.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * API chỉ trả JSON nên header {@code Accept} của client bị bỏ qua và mọi phản hồi (thành công lẫn lỗi) luôn là
 * {@code application/json}. Nhờ vậy {@code Accept: application/xml}, {@code text/plain}, {@code garbage}... không còn gây
 * 406 thân rỗng hay làm lỗi lọt sang ERROR dispatch (bị chặn thành 401 sai mã) như phát hiện F1 của qa (ticket 0027).
 */
@Configuration
public class ContentNegotiationConfig implements WebMvcConfigurer {

    /** Bỏ qua {@code Accept}, mặc định {@code application/json}. */
    @Override
    public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
        configurer.ignoreAcceptHeader(true).defaultContentType(MediaType.APPLICATION_JSON);
    }
}
