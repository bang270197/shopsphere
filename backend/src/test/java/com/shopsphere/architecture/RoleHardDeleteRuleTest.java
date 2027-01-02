package com.shopsphere.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopsphere.architecture.fixture.RoleHardDeleter;
import com.shopsphere.identity.repository.RolePermissionRepository;
import com.shopsphere.identity.repository.RoleRepository;
import com.shopsphere.identity.repository.UserRoleRepository;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

/**
 * Quy tắc kiến trúc: ứng dụng không hard-delete {@code Role}, {@code RolePermission}, {@code UserRole} (ticket 0046, ADR 0032 điểm 6),
 * chỉ xóa mềm bằng {@code deleted_at}. Ánh xạ XRD-35 (cùng mẫu {@link UserHardDeleteRuleTest}).
 */
class RoleHardDeleteRuleTest {

    private static final Class<?>[] REPOSITORIES = {RoleRepository.class, RolePermissionRepository.class, UserRoleRepository.class};

    /** Lời gọi bất kỳ method {@code delete*} trên một trong ba repository. */
    private static final DescribedPredicate<JavaCall<?>> DELETE_ON_ROLE_REPOSITORIES = DescribedPredicate.describe(
            "method delete* on RoleRepository, RolePermissionRepository or UserRoleRepository",
            call -> call.getTarget().getName().startsWith("delete") && java.util.Arrays.stream(REPOSITORIES)
                    .anyMatch(r -> call.getTargetOwner().isAssignableTo(r)));

    private static final ArchRule NO_CALLS = noClasses().should().callMethodWhere(DELETE_ON_ROLE_REPOSITORIES)
            .because("Role, role_permissions, user_roles chỉ được xóa mềm (ADR 0032)");

    private final JavaClasses mainClasses = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.shopsphere");

    /** XRD-35 (xanh): mã thật không gọi và không khai báo method xóa trên ba repository. */
    @Test
    void productionCodeNeverHardDeletesRoles() {
        NO_CALLS.check(mainClasses);
        for (Class<?> repository : REPOSITORIES) {
            methods().that().areDeclaredIn(repository).should().haveNameNotMatching("delete.*")
                    .because("chỉ xóa mềm").check(mainClasses);
        }
    }

    /** XRD-35 (đỏ): lớp mẫu cố ý gọi deleteById/deleteAll bị quy tắc bắt. */
    @Test
    void ruleCatchesAClassThatCallsDelete() {
        JavaClasses violator = new ClassFileImporter().importClasses(RoleHardDeleter.class);

        assertThatThrownBy(() -> NO_CALLS.check(violator))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("deleteById")
                .hasMessageContaining("deleteAll");
        assertThat(violator).isNotEmpty();
    }
}
