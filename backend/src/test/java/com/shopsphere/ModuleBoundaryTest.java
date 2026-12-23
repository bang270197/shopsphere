package com.shopsphere;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Enforces ADR 0003: a module may only touch another module through that module's {@code api} package, and
 * {@code common} must not know about any module.
 */
class ModuleBoundaryTest {

    private static final List<String> MODULES =
            List.of("identity", "catalog", "cart", "order", "inventory", "payment");
    private static final List<String> INTERNAL_PACKAGES =
            List.of("controller", "service", "repository", "domain", "dto", "mapper");

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.shopsphere");

    @Test
    void modulesOnlyUseOtherModulesThroughTheirApiPackage() {
        for (String owner : MODULES) {
            String[] internals = INTERNAL_PACKAGES.stream()
                    .map(p -> "com.shopsphere." + owner + "." + p + "..")
                    .toArray(String[]::new);
            for (String other : MODULES) {
                if (other.equals(owner)) {
                    continue;
                }
                noClasses().that().resideInAPackage("com.shopsphere." + other + "..")
                        .should().dependOnClassesThat().resideInAnyPackage(internals)
                        .because("module '" + other + "' may only use module '" + owner + "' via its api package")
                        .allowEmptyShould(true)
                        .check(classes);
            }
        }
    }

    @Test
    void modulesMayNotReachIntoAnotherModulesRootPackage() {
        // Anything directly in com.shopsphere.<module> (outside api and the known internals) is not public either.
        for (String owner : MODULES) {
            for (String other : MODULES) {
                if (other.equals(owner)) {
                    continue;
                }
                noClasses().that().resideInAPackage("com.shopsphere." + other + "..")
                        .should().dependOnClassesThat()
                        .resideInAPackage("com.shopsphere." + owner)
                        .allowEmptyShould(true)
                        .check(classes);
            }
        }
    }

    @Test
    void commonDoesNotDependOnAnyModule() {
        String[] modulePackages = MODULES.stream().map(m -> "com.shopsphere." + m + "..").toArray(String[]::new);
        noClasses().that().resideInAPackage("com.shopsphere.common..")
                .should().dependOnClassesThat().resideInAnyPackage(modulePackages)
                .allowEmptyShould(true)
                .check(classes);
    }
}
