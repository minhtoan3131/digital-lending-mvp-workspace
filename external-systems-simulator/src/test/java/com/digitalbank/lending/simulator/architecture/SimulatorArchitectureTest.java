package com.digitalbank.lending.simulator.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(
        packages = "com.digitalbank.lending.simulator",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class SimulatorArchitectureTest {

    @ArchTest
    static final ArchRule crm_must_not_depend_on_other_provider_modules =
            noClasses()
                    .that().resideInAPackage("..crm..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..dms..",
                            "..aml..",
                            "..cic..",
                            "..ekyc..",
                            "..rule..",
                            "..fee..",
                            "..core.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule dms_must_not_depend_on_other_provider_modules =
            noClasses()
                    .that().resideInAPackage("..dms..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..crm..",
                            "..aml..",
                            "..cic..",
                            "..ekyc..",
                            "..rule..",
                            "..fee..",
                            "..core.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule aml_must_not_depend_on_other_provider_modules =
            noClasses()
                    .that().resideInAPackage("..aml..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..crm..",
                            "..dms..",
                            "..cic..",
                            "..ekyc..",
                            "..rule..",
                            "..fee..",
                            "..core.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule cic_must_not_depend_on_other_provider_modules =
            noClasses()
                    .that().resideInAPackage("..cic..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..crm..",
                            "..dms..",
                            "..aml..",
                            "..ekyc..",
                            "..rule..",
                            "..fee..",
                            "..core.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule ekyc_must_not_depend_on_other_provider_modules =
            noClasses()
                    .that().resideInAPackage("..ekyc..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..crm..",
                            "..dms..",
                            "..aml..",
                            "..cic..",
                            "..rule..",
                            "..fee..",
                            "..core.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule rule_must_not_depend_on_other_provider_modules =
            noClasses()
                    .that().resideInAPackage("..rule..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..crm..",
                            "..dms..",
                            "..aml..",
                            "..cic..",
                            "..ekyc..",
                            "..fee..",
                            "..core.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule fee_must_not_depend_on_other_provider_modules =
            noClasses()
                    .that().resideInAPackage("..fee..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..crm..",
                            "..dms..",
                            "..aml..",
                            "..cic..",
                            "..ekyc..",
                            "..rule..",
                            "..core.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule core_must_not_depend_on_other_provider_modules =
            noClasses()
                    .that().resideInAPackage("..core..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..crm..",
                            "..dms..",
                            "..aml..",
                            "..cic..",
                            "..ekyc..",
                            "..rule..",
                            "..fee.."
                    ).allowEmptyShould(true);

    @ArchTest
    static final ArchRule simulator_must_not_depend_on_bff_or_saga_source_code =
            noClasses()
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.digitalbank.lending.bff..",
                            "com.digitalbank.lending.saga.."
                    );

    @ArchTest
    static final ArchRule simulator_must_not_use_canonical_lending_domain_model =
            noClasses()
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..loanapplication..",
                            "..disbursement..",
                            "..idempotency..",
                            "..outbox..",
                            "..dlq.."
                    );

    @ArchTest
    static final ArchRule simulator_must_not_use_webflux_or_redis_or_workflow_engine =
            noClasses()
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.web.reactive..",
                            "org.springframework.data.redis..",
                            "io.r2dbc..",
                            "org.springframework.statemachine..",
                            "io.temporal..",
                            "org.camunda.."
                    );

    @ArchTest
    static final ArchRule persistence_framework_must_stay_inside_platform_persistence =
            noClasses()
                    .that().resideOutsideOfPackage("..platform.persistence..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.data.jpa..",
                            "jakarta.persistence..",
                            "org.hibernate..",
                            "org.flywaydb..",
                            "org.postgresql.."
                    )
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule provider_modules_must_not_depend_on_persistence_framework =
            noClasses()
                    .that().resideInAnyPackage(
                            "com.digitalbank.lending.simulator.crm..",
                            "com.digitalbank.lending.simulator.dms..",
                            "com.digitalbank.lending.simulator.aml..",
                            "com.digitalbank.lending.simulator.cic..",
                            "com.digitalbank.lending.simulator.ekyc..",
                            "com.digitalbank.lending.simulator.rule..",
                            "com.digitalbank.lending.simulator.fee..",
                            "com.digitalbank.lending.simulator.core.."
                    )
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.data.jpa..",
                            "jakarta.persistence..",
                            "org.hibernate..",
                            "org.flywaydb..",
                            "org.postgresql.."
                    )
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule global_technical_packages_are_forbidden =
            noClasses()
                    .should().resideInAnyPackage(
                            "com.digitalbank.lending.simulator.controller..",
                            "com.digitalbank.lending.simulator.service..",
                            "com.digitalbank.lending.simulator.repository..",
                            "com.digitalbank.lending.simulator.client..",
                            "com.digitalbank.lending.simulator.mock..",
                            "com.digitalbank.lending.simulator.common..",
                            "com.digitalbank.lending.simulator.util..",
                            "com.digitalbank.lending.simulator.helper.."
                    );

    @ArchTest
    static final ArchRule generic_simulator_service_is_forbidden =
            noClasses()
                    .should().haveSimpleName("SimulatorService");

    @ArchTest
    static final ArchRule generic_mock_service_is_forbidden =
            noClasses()
                    .should().haveSimpleName("GenericMockService");

    /**
     * Ensures that classes in the foundation package do not depend on heavy external
     * frameworks like Spring Web, JPA, or Hibernate.
     */
    @ArchTest
    static final ArchRule foundation_must_not_depend_on_heavy_frameworks =
            noClasses()
                    .that().resideInAPackage("..foundation..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework..",
                            "jakarta.persistence..",
                            "org.hibernate..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule rule_provider_must_not_expose_rest_controller =
            noClasses()
                    .that().resideInAPackage("..rule..")
                    .should().beAnnotatedWith(RestController.class)
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule rest_underwriting_providers_must_not_use_grpc_types =
            noClasses()
                    .that().resideInAnyPackage(
                            "..aml..",
                            "..cic..",
                            "..ekyc..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "io.grpc..",
                            "com.google.protobuf..",
                            "..rule.v1..")
                    .allowEmptyShould(true);

}
