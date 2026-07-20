package com.txnyz.agentops;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ArchitectureRulesTest {

    private static final String[] BUSINESS_MODULES = {
        "identity", "ticket", "knowledge", "rag", "agent", "audit", "servicerequest"
    };

    private static JavaClasses productionClasses;

    @BeforeAll
    static void importProductionClasses() {
        productionClasses = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("com.txnyz.agentops");
    }

    @Test
    void applicationAndDomainLayersDoNotReachInwardToAdapters() {
        for (String module : BUSINESS_MODULES) {
            noClasses()
                    .that()
                    .resideInAPackage(modulePackage(module, "application"))
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            modulePackage(module, "api"),
                            modulePackage(module, "infrastructure"))
                    .because("application use cases must depend on ports and domain types")
                    .allowEmptyShould(true)
                    .check(productionClasses);

            noClasses()
                    .that()
                    .resideInAPackage(modulePackage(module, "domain"))
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            modulePackage(module, "api"),
                            modulePackage(module, "application"),
                            modulePackage(module, "infrastructure"))
                    .because("domain rules must remain independent from delivery and adapters")
                    .allowEmptyShould(true)
                    .check(productionClasses);
        }
    }

    @Test
    void domainLayerIsIndependentFromFrameworksAndMiddleware() {
        noClasses()
                .that()
                .resideInAPackage("com.txnyz.agentops..domain..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "org.springframework..",
                        "org.mybatis..",
                        "com.baomidou..",
                        "io.milvus..",
                        "org.springframework.ai..")
                .because("domain rules must be executable without Spring, MyBatis, Redis, Milvus, or a model")
                .check(productionClasses);
    }

    @Test
    void mapperInterfacesAreOnlyUsedInsideTheirOwningPersistencePackage() {
        for (String module : BUSINESS_MODULES) {
            String persistencePackage = modulePackage(module, "infrastructure.persistence");
            noClasses()
                    .that()
                    .resideOutsideOfPackage(persistencePackage)
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage(persistencePackage)
                    .andShould()
                    .dependOnClassesThat()
                    .haveSimpleNameEndingWith("Mapper")
                    .because("other modules and use cases must use application ports instead of MyBatis mappers")
                    .check(productionClasses);
        }
    }

    @Test
    void businessModulesAreFreeOfDependencyCycles() {
        slices()
                .matching("com.txnyz.agentops.(*)..")
                .namingSlices("$1 module")
                .should()
                .beFreeOfCycles()
                .because("module collaboration must flow through one-way application ports")
                .check(productionClasses);
    }

    private static String modulePackage(String module, String layer) {
        return "com.txnyz.agentops." + module + "." + layer + "..";
    }
}
