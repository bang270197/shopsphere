package com.shopsphere.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Cung cấp đồng hồ UTC dùng chung; test thay bằng đồng hồ cố định để kiểm {@code timestamp}. */
@Configuration
public class ClockConfig {

    /** Đồng hồ hệ thống theo UTC. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
