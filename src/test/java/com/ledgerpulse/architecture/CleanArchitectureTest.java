package com.ledgerpulse.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.ledgerpulse", importOptions = ImportOption.DoNotIncludeTests.class)
class CleanArchitectureTest {

    @ArchTest
    static final ArchRule domainMustNotDependOnOuterLayersOrFrameworks = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..application..",
                    "..infrastructure..",
                    "..interfaces..",
                    "org.springframework..",
                    "software.amazon..",
                    "com.lowagie.."
            );

    @ArchTest
    static final ArchRule applicationMustNotDependOnInfrastructureOrInterfaces = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..infrastructure..",
                    "..interfaces..",
                    "software.amazon..",
                    "com.lowagie.."
            );

    @ArchTest
    static final ArchRule restLayerMustNotDependOnInfrastructure = noClasses()
            .that().resideInAPackage("..interfaces.rest..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..infrastructure..",
                    "software.amazon..",
                    "com.lowagie.."
            );
}
