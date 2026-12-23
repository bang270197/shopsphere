package com.shopsphere.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopsphere.architecture.fixture.UserHardDeleter;
import com.shopsphere.identity.repository.UserRepository;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

/**
 * Quy tắc kiến trúc: ứng dụng không hard-delete {@code User} (ADR 0015 mục 6), chỉ xóa mềm. Ánh xạ TC (ticket 0027): TC-21.
 */
class UserHardDeleteRuleTest {

    /** Lời gọi bất kỳ method {@code delete*} trên {@link UserRepository}. */
    private static final DescribedPredicate<JavaCall<?>> DELETE_ON_USER_REPOSITORY = DescribedPredicate.describe(
            "method delete* on UserRepository",
            call -> call.getTarget().getName().startsWith("delete")
                    && call.getTargetOwner().isAssignableTo(UserRepository.class));

    /** Không lớp nào được gọi {@code UserRepository.delete*}. */
    private static final ArchRule NO_CALLS = noClasses().should().callMethodWhere(DELETE_ON_USER_REPOSITORY)
            .because("User chỉ được xóa mềm, không hard-delete (ADR 0015)");

    /** {@link UserRepository} không tự khai báo method {@code delete*}. */
    private static final ArchRule NO_DECLARED_DELETE = methods().that().areDeclaredIn(UserRepository.class)
            .should().haveNameNotMatching("delete.*")
            .because("User chỉ được xóa mềm, không hard-delete (ADR 0015)");

    private final JavaClasses mainClasses = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.shopsphere");

    /** TC-21 (xanh): mã thật không gọi và không khai báo method xóa trên UserRepository. */
    @Test
    void productionCodeNeverHardDeletesUsers() {
        NO_CALLS.check(mainClasses);
        NO_DECLARED_DELETE.check(mainClasses);
    }

    /** TC-21 (đỏ): lớp mẫu cố ý gọi deleteById/deleteAll bị quy tắc bắt, nêu rõ cả hai lời gọi. */
    @Test
    void ruleCatchesAClassThatCallsDelete() {
        JavaClasses violator = new ClassFileImporter().importClasses(UserHardDeleter.class);

        assertThatThrownBy(() -> NO_CALLS.check(violator))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("deleteById")
                .hasMessageContaining("deleteAll");
        assertThat(violator).isNotEmpty();
    }
}
