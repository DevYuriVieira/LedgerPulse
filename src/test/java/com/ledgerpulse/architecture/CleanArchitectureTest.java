package com.ledgerpulse.architecture;

import com.tngtech.archunit.core.domain.properties.CanBeAnnotated;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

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

    @ArchTest
    static final ArchRule topLevelSlicesMustBeFreeOfCycles = slices()
            .matching("com.ledgerpulse.(*)..")
            .should().beFreeOfCycles();

    @ArchTest
    static final ArchRule noFieldInjectionWithAutowired = noFields()
            .should().beAnnotatedWith(Autowired.class);

    @ArchTest
    static final ArchRule domainEntitiesMustNotExposePublicSetters = noMethods()
            .that().areDeclaredInClassesThat().resideInAPackage("..domain.model..")
            .and().arePublic()
            .should().haveNameStartingWith("set");

    @ArchTest
    static final ArchRule restControllersMustNotReturnJpaEntitiesDirectly = noMethods()
            .that().areDeclaredInClassesThat().resideInAPackage("..interfaces.rest..")
            .and().arePublic()
            .should().haveRawReturnType(CanBeAnnotated.Predicates.annotatedWith(Entity.class));

    @ArchTest
    static final ArchRule restControllersMustResideInRestOrLocalPackages = classes()
            .that().areAnnotatedWith(RestController.class)
            .should().resideInAnyPackage("..interfaces.rest..", "..infrastructure.local..");

    @ArchTest
    static final ArchRule applicationMustNotDependOnServletApi = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAPackage("jakarta.servlet..");

    @ArchTest
    static final ArchRule outboundPortsMustBeInterfacesOrRecords = classes()
            .that().resideInAPackage("..application.port..")
            .should().beInterfaces()
            .orShould().beRecords();
}
