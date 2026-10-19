package com.digitalbank.lending.saga.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.loanapplication.api.ApplyContractSignatureCommand;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationPort;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventUseCase;


/** Protects the existing loan application boundaries without reorganizing production packages. */
@AnalyzeClasses(packages = "com.digitalbank.lending.saga",
        importOptions = ImportOption.DoNotIncludeTests.class)
class LoanApplicationArchitectureTest {

    @ArchTest
    static final ArchRule core_must_not_depend_on_transport_or_persistence = noClasses()
            .that().resideInAnyPackage("..loanapplication.api..", "..loanapplication.internal..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework.web..", "jakarta.servlet..", "jakarta.persistence..",
                    "org.hibernate..", "org.springframework.data..", "..platform.persistence..",
                    "..loanapplication.adapter..");

    @ArchTest
    static final ArchRule controller_must_not_call_store = noClasses()
            .that().haveFullyQualifiedName(
                    "com.digitalbank.lending.saga.loanapplication.adapter.in.web."
                            + "InternalLoanApplicationController")
            .should().dependOnClassesThat()
            .haveFullyQualifiedName(LoanApplicationStore.class.getName());

    @ArchTest
    static final ArchRule persistence_must_not_depend_on_web_dtos = noClasses()
            .that().resideInAPackage("..platform.persistence.loanapplication..")
            .should().dependOnClassesThat().resideInAPackage("..loanapplication.adapter.in.web..");

    @ArchTest
    static final ArchRule otp_adapter_must_implement_application_port = classes()
            .that().haveFullyQualifiedName(
                    "com.digitalbank.lending.saga.loanapplication.adapter.out.otp."
                            + "ConfiguredContractOtpVerificationAdapter")
            .should().implement(ContractOtpVerificationPort.class);

    @ArchTest
    static final ArchRule signing_service_must_not_open_a_transaction = noClasses()
            .that().haveFullyQualifiedName(
                    "com.digitalbank.lending.saga.loanapplication.internal.SignLoanContractService")
            .should().beAnnotatedWith("org.springframework.transaction.annotation.Transactional");

    @ArchTest
    static final ArchRule signing_method_must_not_open_a_transaction = noMethods()
            .that().areDeclaredInClassesThat().haveFullyQualifiedName(
                    "com.digitalbank.lending.saga.loanapplication.internal.SignLoanContractService")
            .should().beAnnotatedWith("org.springframework.transaction.annotation.Transactional");

    @ArchTest
    static final ArchRule loan_application_must_not_retry_methods = noMethods()
            .that().areDeclaredInClassesThat().resideInAPackage("..loanapplication..")
            .should().beAnnotatedWith("org.springframework.retry.annotation.Retryable");

    @ArchTest
    static final ArchRule loan_application_must_not_retry_classes = noClasses()
            .that().resideInAPackage("..loanapplication..")
            .should().beAnnotatedWith("org.springframework.retry.annotation.Retryable");

    @ArchTest
    static final ArchRule persistence_command_must_not_contain_otp = noFields()
            .that().areDeclaredInClassesThat()
            .haveFullyQualifiedName(ApplyContractSignatureCommand.class.getName())
            .should().haveNameMatching("(?i).*otp.*");

    @ArchTest
    static final ArchRule loan_application_must_not_depend_on_future_workflows =
            noClasses()
                    .that().resideInAnyPackage(
                            "..loanapplication.api..",
                            "..loanapplication.internal..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "..disbursement..",
                            "..outbox..",
                            "..dlq..");

    @ArchTest
    static final ArchRule web_must_not_record_security_audit_directly =
            noClasses()
                    .that().resideInAPackage(
                            "..loanapplication.adapter.in.web..")
                    .should().dependOnClassesThat()
                    .haveFullyQualifiedName(
                            RecordSecurityAuditEventUseCase.class.getName());


    @Test
    void status_ShouldKeepSigningAsAFlag_WhenCanonicalStatesAreListed() {
        assertThat(Arrays.stream(LoanApplicationStatus.values()).map(Enum::name).toList())
                .doesNotContain("SIGNED");
    }
}
