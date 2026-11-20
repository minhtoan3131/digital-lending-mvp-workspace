package com.digitalbank.lending.bff.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(
        packages = "com.digitalbank.lending.bff",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class BffArchitectureTest {

    @ArchTest
    static final ArchRule dashboard_must_not_depend_on_other_features =
            noClasses()
                    .that().resideInAPackage("..dashboard..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..document..",
                            "..loanapplication.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule document_must_not_depend_on_other_features =
            noClasses()
                    .that().resideInAPackage("..document..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..dashboard..",
                            "..loanapplication.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule loan_application_must_not_depend_on_other_features =
            noClasses()
                    .that().resideInAPackage("..loanapplication..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..dashboard..",
                            "..document.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule application_core_must_not_depend_on_adapters =
            noClasses()
                    .that().resideInAPackage("..application..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..adapter..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule application_core_must_not_depend_on_transport_or_clients =
            noClasses()
                    .that().resideInAPackage("..application..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.web..",
                            "org.springframework.data.redis..",
                            "jakarta.servlet..",
                            "java.net.http.."
                    )
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule inbound_adapters_must_not_depend_on_outbound_adapters =
            noClasses()
                    .that().resideInAPackage("..adapter.in..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..adapter.out..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule bff_must_not_use_persistence_or_webflux_types =
            noClasses()
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.web.reactive..",
                            "org.springframework.data.jpa..",
                            "jakarta.persistence..",
                            "org.hibernate..",
                            "org.flywaydb.."
                    );

    @ArchTest
    static final ArchRule bff_must_not_depend_on_other_service_source_code =
            noClasses()
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.digitalbank.lending.saga..",
                            "com.digitalbank.lending.simulator.."
                    );

    // No global controller, service, client or repository package.
    @ArchTest
    static final ArchRule global_technical_packages_are_forbidden =
            noClasses()
                    .should().resideInAnyPackage(
                            "com.digitalbank.lending.bff.controller..",
                            "com.digitalbank.lending.bff.service..",
                            "com.digitalbank.lending.bff.client..",
                            "com.digitalbank.lending.bff.repository..",
                            "com.digitalbank.lending.bff.common..",
                            "com.digitalbank.lending.bff.util..",
                            "com.digitalbank.lending.bff.helper.."
                    );

    @ArchTest
    static final ArchRule provider_wire_models_must_not_be_public =
            classes()
                    .that().resideInAPackage("..adapter.out..")
                    .and().haveSimpleNameEndingWith("WireResponse")
                    .should().notBePublic()
                    .allowEmptyShould(true);
}