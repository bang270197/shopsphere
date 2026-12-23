package com.shopsphere.common.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * Chứng minh MapStruct được cấu hình đúng: processor sinh bean Spring (mặc định {@code componentModel=spring}, không cần
 * khai báo trong {@code @Mapper}) và ánh xạ đúng. Ánh xạ TC (ticket 0027): TC-18.
 */
@SpringJUnitConfig(classes = {MapStructSetupTest.Config.class})
class MapStructSetupTest {

    /** Cấu hình nạp bean mapper sinh ra (lớp {@code SampleMapperImpl}). */
    @org.springframework.context.annotation.Configuration
    @org.springframework.context.annotation.ComponentScan(basePackageClasses = SampleMapper.class)
    static class Config {
    }

    @Autowired
    ApplicationContext context;

    @Autowired
    SampleMapper mapper;

    /** TC-18: bean sinh ra là {@code @Component} Spring và ánh xạ đúng giá trị. */
    @Test
    void generatedMapperIsASpringBeanAndMapsCorrectly() {
        assertThat(mapper.getClass().isAnnotationPresent(Component.class)).isTrue();
        assertThat(context.getBeansOfType(SampleMapper.class)).hasSize(1);
        assertThat(mapper.toTarget(new SampleMapper.Source("An", 30)))
                .isEqualTo(new SampleMapper.Target("An", 30));
    }
}
