package com.swaggeraiagent.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Enforces the tier and layer rules of IMPLEMENTATION_PLAN.md section 2. A violation fails the build.
 */
class ArchitectureTest {

    private static final String ROOT = "com.swaggeraiagent";
    private static final List<String> MODULES = List.of("discovery", "ingestion", "registry", "indexing",
            "retrieval", "orchestration", "execution", "governance");

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(ROOT);
    }

    @Test
    void domainLayerIsFrameworkFree() {
        ArchRule rule = noClasses().that().resideInAPackage("..domain..")
                .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "tools.jackson..",
                        "com.fasterxml..", "jakarta..", "java.sql..", "org.slf4j..")
                .because("domain models must stay independent of frameworks and persistence");
        rule.check(classes);
    }

    @Test
    void applicationLayerDoesNotDependOnAdaptersOrFrameworkIntegrations() {
        ArchRule rule = noClasses().that().resideInAPackage("..application..")
                .should().dependOnClassesThat().resideInAnyPackage("..infrastructure..", "..web..",
                        "org.springframework.ai..", "org.springframework.jdbc..", "org.springframework.web..",
                        "jakarta.servlet..", "java.net.http..")
                .because("use cases talk to the outside world only through ports");
        rule.check(classes);
    }

    @Test
    void modulesUseEachOtherOnlyThroughPublishedApis() {
        for (String module : MODULES) {
            String[] otherInternals = MODULES.stream()
                    .filter(other -> !other.equals(module))
                    .flatMap(other -> List.of(ROOT + "." + other + ".domain..", ROOT + "." + other + ".application..",
                            ROOT + "." + other + ".infrastructure..").stream())
                    .toArray(String[]::new);
            noClasses().that().resideInAPackage(ROOT + "." + module + "..")
                    .should().dependOnClassesThat().resideInAnyPackage(otherInternals)
                    .because("cross-module calls must go through the other module's api package")
                    .check(classes);
        }
    }

    @Test
    void webAndBootstrapDependOnlyOnPublishedApis() {
        String[] internals = MODULES.stream()
                .flatMap(m -> List.of(ROOT + "." + m + ".domain..", ROOT + "." + m + ".application..",
                        ROOT + "." + m + ".infrastructure..").stream())
                .toArray(String[]::new);
        noClasses().that().resideInAnyPackage(ROOT + ".web..", ROOT + ".bootstrap..")
                .should().dependOnClassesThat().resideInAnyPackage(internals)
                .check(classes);
    }

    @Test
    void sharedKernelDependsOnNoModule() {
        noClasses().that().resideInAPackage(ROOT + ".shared..")
                .should().dependOnClassesThat().resideInAnyPackage(MODULES.stream()
                        .map(m -> ROOT + "." + m + "..").toArray(String[]::new))
                .check(classes);
    }

    @Test
    void modulesAreFreeOfCycles() {
        slices().matching(ROOT + ".(*)..").should().beFreeOfCycles().check(classes);
    }

    @Test
    void onlyExecutionInfrastructureMakesOutboundHttpCallsToTargetServices() {
        noClasses().that().resideOutsideOfPackages(ROOT + ".execution.infrastructure..",
                        ROOT + ".ingestion.infrastructure..")
                .should().dependOnClassesThat().resideInAnyPackage("java.net.http..")
                .because("only the governed executor (and the spec fetcher) may call other services")
                .check(classes);
    }
}
