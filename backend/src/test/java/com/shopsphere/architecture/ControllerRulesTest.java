package com.shopsphere.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopsphere.architecture.fixture.CompliantController;
import com.shopsphere.architecture.fixture.NotABaseController;
import com.shopsphere.architecture.fixture.UnsupportedVersionController;
import com.shopsphere.common.api.ApiVersion;
import com.shopsphere.common.api.BaseController;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RestController;

/**
 * Quy tắc kiến trúc cho controller (chỉ mã production; lớp trong {@code src/test} được miễn): mọi
 * {@code @RestController} kế thừa {@code BaseController} (ADR 0016) và {@code @ApiVersion} chỉ nhận giá trị thuộc
 * danh sách phiên bản được hỗ trợ (ADR 0017). Mỗi quy tắc có một lớp mẫu vi phạm để chứng minh quy tắc thực sự bắt lỗi.
 */
class ControllerRulesTest {

    /** Mọi {@code @RestController} phải kế thừa {@link BaseController}. */
    private static final ArchRule EXTENDS_BASE_CONTROLLER = classes().that().areAnnotatedWith(RestController.class)
            .should().beAssignableTo(BaseController.class)
            .because("mọi controller kế thừa BaseController để dựng response (ADR 0016)");

    /** Giá trị {@code @ApiVersion} phải thuộc {@link ApiVersion#SUPPORTED_VERSIONS}. */
    private static final ArchRule VERSION_IS_SUPPORTED = classes().that().areAnnotatedWith(ApiVersion.class)
            .should(haveSupportedVersion())
            .allowEmptyShould(true) // hiện chưa controller production nào khai báo @ApiVersion (mặc định v1)
            .because("@ApiVersion phải nằm trong danh sách phiên bản được hỗ trợ (ADR 0017)");

    private final JavaClasses mainClasses = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.shopsphere");

    /** Điều kiện: giá trị của {@code @ApiVersion} trên lớp thuộc danh sách hỗ trợ. */
    private static ArchCondition<JavaClass> haveSupportedVersion() {
        return new ArchCondition<>("có @ApiVersion thuộc " + ApiVersion.SUPPORTED_VERSIONS) {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                int value = javaClass.getAnnotationOfType(ApiVersion.class).value();
                boolean supported = ApiVersion.SUPPORTED_VERSIONS.contains(value);
                events.add(new SimpleConditionEvent(javaClass, supported,
                        javaClass.getName() + " khai báo @ApiVersion(" + value + ") ngoài danh sách hỗ trợ "
                                + ApiVersion.SUPPORTED_VERSIONS));
            }
        };
    }

    /** Xanh: mã production thật tuân thủ cả hai quy tắc, và có controller để quy tắc không rỗng. */
    @Test
    void productionControllersObeyRules() {
        assertThat(mainClasses.that(com.tngtech.archunit.base.DescribedPredicate.describe("là @RestController",
                c -> c.isAnnotatedWith(RestController.class)))).isNotEmpty();

        EXTENDS_BASE_CONTROLLER.check(mainClasses);
        VERSION_IS_SUPPORTED.check(mainClasses);
    }

    /** Đỏ: lớp {@code @RestController} không kế thừa BaseController bị bắt và nêu đúng tên lớp. */
    @Test
    void ruleCatchesControllerWithoutBaseController() {
        JavaClasses violator = new ClassFileImporter().importClasses(NotABaseController.class);

        assertThatThrownBy(() -> EXTENDS_BASE_CONTROLLER.check(violator))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(NotABaseController.class.getName());
    }

    /** Đỏ: {@code @ApiVersion(9)} ngoài danh sách hỗ trợ bị bắt. */
    @Test
    void ruleCatchesUnsupportedApiVersion() {
        JavaClasses violator = new ClassFileImporter().importClasses(UnsupportedVersionController.class);

        assertThatThrownBy(() -> VERSION_IS_SUPPORTED.check(violator))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("@ApiVersion(9)");
    }

    /** Xanh: lớp mẫu hợp lệ (kế thừa BaseController, phiên bản 1) qua cả hai quy tắc. */
    @Test
    void ruleAcceptsCompliantController() {
        JavaClasses compliant = new ClassFileImporter().importClasses(CompliantController.class, BaseController.class);

        EXTENDS_BASE_CONTROLLER.check(compliant);
        VERSION_IS_SUPPORTED.check(compliant);
    }
}
