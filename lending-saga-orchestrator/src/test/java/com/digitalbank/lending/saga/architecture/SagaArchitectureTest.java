package com.digitalbank.lending.saga.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.audit.api.SecurityAuditEventStorePort;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import org.springframework.transaction.annotation.Transactional;


@AnalyzeClasses(
        packages = "com.digitalbank.lending.saga",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class SagaArchitectureTest {

    @ArchTest
    static final ArchRule loanapplication_internal_must_not_be_used_by_other_modules =
            noClasses()
                    .that().resideOutsideOfPackage("..loanapplication..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..loanapplication.internal..");

    /** Other modules may use only the disbursement domain and inbound ports. */
    @ArchTest
    static final ArchRule disbursement_implementation_must_not_be_used_by_other_modules =
            noClasses()
                    .that().resideOutsideOfPackage("..disbursement..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..disbursement.application.service..",
                            "..disbursement.application.port.out..",
                            "..disbursement.adapter..");

    /** The dependency goes one way: the loan application module must not use disbursement. */
    @ArchTest
    static final ArchRule loanapplication_must_not_depend_on_disbursement =
            noClasses()
                    .that().resideInAPackage("..loanapplication..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..disbursement..");

    @ArchTest
    static final ArchRule disbursement_confirmation_policy_must_remain_pure =
            noClasses()
                    .that().haveNameMatching(
                            ".*\\.DisbursementConfirmation(Guard|Decision)$")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework..",
                            "jakarta.persistence..",
                            "org.hibernate..",
                            "java.net..",
                            "okhttp3..",
                            "io.grpc..",
                            "..adapter..",
                            "..repository..",
                            "..platform.persistence..",
                            "..audit..",
                            "..idempotency..",
                            "..outbox..",
                            "..fee..");


    @ArchTest
    static final ArchRule idempotency_internal_must_not_be_used_by_other_modules =
            noClasses()
                    .that().resideOutsideOfPackage("..idempotency..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..idempotency.internal..");

    @ArchTest
    static final ArchRule outbox_internal_must_not_be_used_by_other_modules =
            noClasses()
                    .that().resideOutsideOfPackage("..outbox..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..outbox.internal..");

    @ArchTest
    static final ArchRule dlq_internal_must_not_be_used_by_other_modules =
            noClasses()
                    .that().resideOutsideOfPackage("..dlq..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..dlq.internal..");

    @ArchTest
    static final ArchRule operations_internal_must_not_be_used_by_other_modules =
            noClasses()
                    .that().resideOutsideOfPackage("..operations..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..operations.internal..");

    @ArchTest
    static final ArchRule audit_internal_must_not_be_used_by_other_modules =
            noClasses()
                    .that().resideOutsideOfPackage("..audit..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..audit.internal..");

    @ArchTest
    static final ArchRule audit_api_must_not_depend_on_implementation =
            noClasses()
                    .that().resideInAPackage("..audit.api..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..audit.internal..",
                            "..platform.persistence..",
                            "org.springframework..",
                            "jakarta.persistence..",
                            "org.hibernate..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule audit_internal_must_not_depend_on_persistence_implementation =
            noClasses()
                    .that().resideInAPackage("..audit.internal..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..platform.persistence.audit..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule audit_persistence_adapter_must_implement_store_port =
            classes()
                    .that().haveSimpleName("JpaSecurityAuditEventStoreAdapter")
                    .should().implement(SecurityAuditEventStorePort.class);

    @ArchTest
    static final ArchRule loan_application_web_must_not_access_audit_persistence =
            noClasses()
                    .that().resideInAPackage("..loanapplication.adapter.in.web..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..platform.persistence.audit..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule audit_must_not_expose_rest_controller =
            noClasses()
                    .that().resideInAPackage("..audit..")
                    .should().beAnnotatedWith(RestController.class)
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule query_internal_must_not_be_used_by_other_modules =
            noClasses()
                    .that().resideOutsideOfPackage("..query..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..query.internal..");

    @ArchTest
    static final ArchRule domain_must_not_depend_on_spring_web_or_persistence =
            noClasses()
                    .that().resideInAnyPackage(
                            "..domain..",
                            "..internal.domain.."
                    )
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.web..",
                            "org.springframework.data..",
                            "jakarta.persistence..",
                            "org.hibernate.."
                    )
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule application_core_must_not_depend_on_transport =
            noClasses()
                    .that().resideInAnyPackage(
                            "..application..",
                            "..internal.application.."
                    )
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.web..",
                            "jakarta.servlet.."
                    )
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule inbound_adapters_must_not_call_repositories_directly =
            noClasses()
                    .that().resideInAnyPackage(
                            "..adapter.in..",
                            "..web.."
                    )
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..repository..",
                            "..persistence.."
                    )
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule inbound_adapters_must_not_call_provider_clients_directly =
            noClasses()
                    .that().resideInAnyPackage(
                            "..adapter.in..",
                            "..web.."
                    )
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..adapter.out..",
                            "..client.."
                    )
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule workers_must_not_update_state_through_persistence_directly =
            noClasses()
                    .that().resideInAPackage("..worker..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..platform.persistence.loanapplication..",
                            "..platform.persistence.disbursement..",
                            "..platform.persistence.idempotency.."
                    )
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule saga_must_not_use_webflux_or_workflow_engine =
            noClasses()
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.web.reactive..",
                            "org.springframework.statemachine..",
                            "io.temporal..",
                            "org.camunda.."
                    );

    @ArchTest
    static final ArchRule saga_must_not_depend_on_other_service_source_code =
            noClasses()
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.digitalbank.lending.bff..",
                            "com.digitalbank.lending.simulator.."
                    );

    @ArchTest
    static final ArchRule global_technical_packages_are_forbidden =
            noClasses()
                    .should().resideInAnyPackage(
                            "com.digitalbank.lending.saga.controller..",
                            "com.digitalbank.lending.saga.service..",
                            "com.digitalbank.lending.saga.repository..",
                            "com.digitalbank.lending.saga.client..",
                            "com.digitalbank.lending.saga.common..",
                            "com.digitalbank.lending.saga.util..",
                            "com.digitalbank.lending.saga.helper.."
                    );

    @ArchTest
    static final ArchRule god_saga_service_is_forbidden =
            noClasses()
                    .should().haveSimpleName("SagaService");

    @ArchTest
    static final ArchRule persistence_framework_must_stay_inside_persistence_boundary =
            noClasses()
                    .that().resideOutsideOfPackage("..platform.persistence..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "jakarta.persistence..",
                            "org.hibernate..",
                            "org.springframework.data.jpa.."
                    )
                    .allowEmptyShould(true);


    @ArchTest
    static final ArchRule foundation_must_not_depend_on_persistence_framework =
            noClasses()
                    .that().resideInAPackage("..foundation..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "jakarta.persistence..",
                            "org.hibernate..",
                            "org.springframework.data..",
                            "org.springframework.transaction.."
                    )
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule loan_application_api_must_not_depend_on_implementation =
            noClasses()
                    .that().resideInAPackage("..loanapplication.api..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..loanapplication.internal..",
                            "..loanapplication.adapter..",
                            "..platform.persistence..",
                            "org.springframework..",
                            "jakarta.persistence..",
                            "org.hibernate.."
                    )
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule idempotency_api_must_not_depend_on_implementation =
            noClasses()
                    .that().resideInAPackage("..idempotency.api..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..idempotency.internal..",
                            "..platform.persistence..",
                            "org.springframework..",
                            "jakarta.persistence..",
                            "org.hibernate.."
                    )
                    .allowEmptyShould(true);


    @ArchTest
    static final ArchRule underwriting_core_must_not_depend_on_provider_transports =
            noClasses()
                    .that().resideInAnyPackage(
                            "..underwriting.domain..",
                            "..underwriting.application..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.web..",
                            "io.grpc..",
                            "com.google.protobuf..",
                            "..underwriting.adapter.out.simulator.rule.v1..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule generated_rule_types_must_stay_in_simulator_adapter =
            noClasses()
                    .that().resideOutsideOfPackage(
                            "..underwriting.adapter.out.simulator..")
                    .should().dependOnClassesThat()
                    .resideInAPackage(
                            "..underwriting.adapter.out.simulator.rule.v1..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule underwriting_worker_must_use_inbound_ports =
            noClasses()
                    .that()
                    .resideInAPackage("..underwriting.adapter.in.worker..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "..underwriting.application.port.out..",
                            "..platform.persistence..",
                            "..underwriting.adapter.out..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule underwriting_orchestration_must_not_be_transactional =
            noClasses()
                    .that()
                    .haveSimpleName("UnderwritingOrchestrationService")
                    .should()
                    .beAnnotatedWith(
                            org.springframework.transaction.annotation.Transactional.class)
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule underwriting_core_must_not_depend_on_outer_technology =
            noClasses()
                    .that().resideInAnyPackage(
                            "..underwriting.domain..",
                            "..underwriting.application..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.web..",
                            "org.springframework.data..",
                            "jakarta.persistence..",
                            "org.hibernate..",
                            "io.grpc..",
                            "com.google.protobuf..",
                            "..underwriting.adapter..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule underwriting_provider_adapters_must_not_depend_on_loan_state =
            noClasses()
                    .that().resideInAPackage("..underwriting.adapter.out.simulator..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..loanapplication..",
                            "..platform.persistence..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule underwriting_provider_adapters_must_not_own_execution_transition =
            noClasses()
                    .that().resideInAPackage("..underwriting.adapter.out.simulator..")
                    .should().dependOnClassesThat()
                    .haveSimpleName("UnderwritingExecution")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule underwriting_must_not_expose_rest_api =
            noClasses()
                    .that().resideInAPackage("..underwriting..")
                    .should().beAnnotatedWith(RestController.class)
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule underwriting_must_not_depend_on_future_capabilities =
            noClasses()
                    .that().resideInAPackage("..underwriting..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..disbursement..",
                            "..outbox..",
                            "..dlq..",
                            "..fee..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule disbursement_core_must_not_depend_on_outer_technology =
            noClasses()
                    .that().resideInAnyPackage(
                            "..disbursement.domain..",
                            "..disbursement.application..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.web..",
                            "org.springframework.data..",
                            "jakarta.persistence..",
                            "org.hibernate..",
                            "io.grpc..",
                            "com.google.protobuf..",
                            "..disbursement.adapter..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule disbursement_core_must_not_depend_on_service_token =
            noClasses()
                    .that().resideInAnyPackage(
                            "..disbursement.domain..",
                            "..disbursement.application..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..platform.security.m2m..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule disbursement_orchestration_must_not_be_transactional =
            noClasses()
                    .that().haveSimpleName("DisbursementOrchestrationService")
                    .should().beAnnotatedWith(Transactional.class)
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule generated_fee_types_must_stay_in_fee_adapter =
            noClasses()
                    .that().resideOutsideOfPackage("..disbursement.adapter.out.simulator..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..disbursement.adapter.out.simulator.fee.v1..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule disbursement_provider_adapters_must_not_depend_on_loan_state =
            noClasses()
                    .that().resideInAPackage("..disbursement.adapter.out.simulator..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..loanapplication..",
                            "..platform.persistence..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule disbursement_provider_adapters_must_not_change_ticket_state =
            noClasses()
                    .that().resideInAPackage("..disbursement.adapter.out.simulator..")
                    .should().dependOnClassesThat()
                    .haveSimpleNameStartingWith("DisbursementTransaction")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule disbursement_worker_must_use_inbound_ports =
            noClasses()
                    .that().resideInAPackage("..disbursement.adapter.in.worker..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "..disbursement.application.port.out..",
                            "..disbursement.application.service..",
                            "..disbursement.adapter.out..",
                            "..platform.persistence..")
                    .allowEmptyShould(true);

    /**
     * Protects the runtime audit boundary from accidental update or delete methods.
     */
    @Test
    void securityAuditStorePort_ShouldExposeAppendOnly_WhenMethodsAreListed() {
        assertThat(Arrays.stream(SecurityAuditEventStorePort.class.getDeclaredMethods())
                .map(method -> method.getName())
                .toList())
                .containsExactly("append");
    }


    @ArchTest
    static final ArchRule security_audit_service_must_not_own_transaction =
            noClasses()
                    .that().haveSimpleName("RecordSecurityAuditEventService")
                    .should().beAnnotatedWith(Transactional.class);

    @ArchTest
    static final ArchRule security_audit_service_methods_must_not_own_transaction =
            noMethods()
                    .that().areDeclaredInClassesThat()
                    .haveSimpleName("RecordSecurityAuditEventService")
                    .should().beAnnotatedWith(Transactional.class);

    @ArchTest
    static final ArchRule security_audit_transaction_public_methods_must_be_transactional =
            methods()
                    .that().areDeclaredInClassesThat()
                    .haveSimpleName("SecurityAuditTransaction")
                    .and().arePublic()
                    .should().beAnnotatedWith(Transactional.class);

}