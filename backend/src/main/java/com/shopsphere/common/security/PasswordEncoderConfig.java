package com.shopsphere.common.security;

import com.shopsphere.common.config.AppProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Khai báo bean băm mật khẩu BCrypt dùng chung (không dùng tiền tố {@code {id}} của delegating encoder). */
@Configuration
public class PasswordEncoderConfig {

    /** BCrypt với strength lấy từ {@code app.security.bcrypt-strength} (mặc định 10). */
    @Bean
    PasswordEncoder passwordEncoder(AppProperties props) {
        return new BCryptPasswordEncoder(props.security().bcryptStrength());
    }
}
