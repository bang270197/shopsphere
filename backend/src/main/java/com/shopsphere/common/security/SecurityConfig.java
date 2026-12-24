package com.shopsphere.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopsphere.common.config.AppProperties;
import com.shopsphere.common.api.ApiResponseFactory;
import com.shopsphere.common.error.ErrorCode;
import com.shopsphere.common.logging.CorrelationKeys;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/** Bảo mật nền: stateless, mở health, đăng ký và đăng nhập, từ chối mọi thứ còn lại cho tới khi có ticket xác thực; 401/403 dạng bao. */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Chuỗi lọc chính: không session, CSRF tắt (API token), chỉ health, đăng ký và đăng nhập mở. */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper mapper, ApiResponseFactory responses) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // stateless token API, no cookie session to protect
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        // Đăng ký công khai: mở đúng một đường dẫn và đúng phương thức POST (ticket 0028).
                        // Thêm phiên bản API mới (ADR 0017): mỗi phiên bản của một endpoint công khai phải được mở TƯỜNG MINH
                        // bằng một dòng riêng (ví dụ POST "/api/v2/auth/register"); KHÔNG dùng ký tự thay thế cho số phiên bản
                        // ("/api/v*/..."), để đường dẫn của phiên bản mới không bị mở âm thầm. Phiên bản chưa mở rơi vào denyAll.
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register").permitAll()
                        // Đăng nhập công khai (ticket 0031): đúng một đường dẫn, đúng phương thức POST.
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(entryPoint(mapper, responses))
                        .accessDeniedHandler(accessDenied(mapper, responses)));
        return http.build();
    }

    /** CORS cho {@code /api/**} theo danh sách origin cấu hình. */
    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties props) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(props.cors().allowedOrigins());
        // Cookie refresh token cần gửi kèm request cross-origin (client dùng credentials: include): bắt buộc origin cụ thể,
        // không bao giờ "*" (ADR 0019 điểm 6); CorrelationFilter đọc cùng cấu hình này cho phản hồi 400 của nó.
        config.setAllowCredentials(true);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        // Client gửi được X-Client-Message-Id và đọc được hai header tương quan của phản hồi (ADR 0018).
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", CorrelationKeys.CLIENT_MESSAGE_ID_HEADER));
        config.setExposedHeaders(List.of(CorrelationKeys.REQUEST_ID_HEADER, CorrelationKeys.CLIENT_MESSAGE_ID_HEADER));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    /** 401 dạng bao khi chưa đăng nhập. */
    private static AuthenticationEntryPoint entryPoint(ObjectMapper mapper, ApiResponseFactory responses) {
        return (request, response, ex) -> write(mapper, response, ErrorCode.UNAUTHORIZED, responses);
    }

    /** 403 dạng bao khi đã đăng nhập nhưng bị từ chối. */
    private static AccessDeniedHandler accessDenied(ObjectMapper mapper, ApiResponseFactory responses) {
        return (request, response, ex) -> write(mapper, response, ErrorCode.FORBIDDEN, responses);
    }

    /** Ghi body lỗi {@code ApiResponse} dạng JSON UTF-8 với status của mã lỗi. */
    private static void write(ObjectMapper mapper, jakarta.servlet.http.HttpServletResponse response,
            ErrorCode errorCode, ApiResponseFactory responses) throws java.io.IOException {
        response.setStatus(errorCode.getHttpStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        mapper.writeValue(response.getOutputStream(), responses.failure(errorCode));
    }
}
