package com.shopsphere.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopsphere.architecture.fixture.Slf4jUser;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

/**
 * Quy tắc kiến trúc cho log (ADR 0018): mã production trong {@code com.shopsphere} không dùng {@code org.slf4j} trực
 * tiếp (dùng {@code @Log4j2}), và Logback không còn trên classpath. Có lớp mẫu vi phạm chứng minh quy tắc bắt được lỗi.
 * Ánh xạ TC: 01 và 03.
 */
class LoggingRulesTest {

    /** Không lớp nào trong {@code com.shopsphere} phụ thuộc {@code org.slf4j}. */
    private static final ArchRule NO_SLF4J = noClasses().that().resideInAPackage("com.shopsphere..")
            .should().dependOnClassesThat().resideInAPackage("org.slf4j..")
            .because("log dùng @Log4j2 của Lombok, không dùng SLF4J trực tiếp (ADR 0018)");

    /** Xanh: mã production thật không vi phạm (và có lớp để quy tắc không rỗng). */
    @Test
    void productionCodeDoesNotUseSlf4j() {
        JavaClasses main = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.shopsphere");
        assertThat(main.size()).isGreaterThan(50);

        NO_SLF4J.check(main);
    }

    /** Đỏ: lớp mẫu có {@code org.slf4j.Logger} bị bắt và nêu đúng tên lớp. */
    @Test
    void ruleCatchesAClassThatUsesSlf4j() {
        JavaClasses violator = new ClassFileImporter().importClasses(Slf4jUser.class);

        assertThatThrownBy(() -> NO_SLF4J.check(violator)).isInstanceOf(AssertionError.class)
                .hasMessageContaining(Slf4jUser.class.getName()).hasMessageContaining("org.slf4j");
    }

    /** TC-01: Logback không còn trên classpath; backend log là Log4j2. */
    @Test
    void logbackIsNotOnTheClasspathAndLog4j2IsTheBackend() {
        assertThatThrownBy(() -> Class.forName("ch.qos.logback.classic.Logger"))
                .isInstanceOf(ClassNotFoundException.class);
        assertThatThrownBy(() -> Class.forName("ch.qos.logback.core.Appender"))
                .isInstanceOf(ClassNotFoundException.class);
        assertThat(org.slf4j.LoggerFactory.getILoggerFactory().getClass().getName().toLowerCase()).contains("log4j");
        assertThat(org.apache.logging.log4j.LogManager.getContext(false))
                .isInstanceOf(org.apache.logging.log4j.core.LoggerContext.class);
    }
}
