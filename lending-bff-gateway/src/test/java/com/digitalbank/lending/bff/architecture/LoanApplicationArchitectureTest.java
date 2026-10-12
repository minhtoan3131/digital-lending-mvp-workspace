package com.digitalbank.lending.bff.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.digitalbank.lending.bff.loanapplication.application.LoadLoanApplicationPort;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractPort;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Protects public adapters and application ports without allowing direct Saga database access. */
@AnalyzeClasses(packages = "com.digitalbank.lending.bff",
        importOptions = ImportOption.DoNotIncludeTests.class)
class LoanApplicationArchitectureTest {

    @ArchTest
    static final ArchRule core_must_not_depend_on_http_or_json = noClasses()
            .that().resideInAPackage("..loanapplication.application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework.web..", "jakarta.servlet..", "java.net.http..",
                    "com.fasterxml.jackson..", "..loanapplication.adapter..");

    @ArchTest
    static final ArchRule public_adapters_must_not_call_load_port = noClasses()
            .that().resideInAPackage("..loanapplication.adapter.in.web..")
            .should().dependOnClassesThat()
            .haveFullyQualifiedName(LoadLoanApplicationPort.class.getName());

    @ArchTest
    static final ArchRule public_adapters_must_not_call_signing_port = noClasses()
            .that().resideInAPackage("..loanapplication.adapter.in.web..")
            .should().dependOnClassesThat()
            .haveFullyQualifiedName(SignLoanContractPort.class.getName());

    @ArchTest
    static final ArchRule query_adapter_must_implement_load_port = classes()
            .that().haveFullyQualifiedName(
                    "com.digitalbank.lending.bff.loanapplication.adapter.out.saga."
                            + "SagaLoanApplicationQueryAdapter")
            .should().implement(LoadLoanApplicationPort.class);

    @ArchTest
    static final ArchRule signing_adapter_must_implement_signing_port = classes()
            .that().haveFullyQualifiedName(
                    "com.digitalbank.lending.bff.loanapplication.adapter.out.saga."
                            + "SagaContractSigningAdapter")
            .should().implement(SignLoanContractPort.class);

    @ArchTest
    static final ArchRule bff_must_not_access_a_database = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage(
                    "java.sql..", "javax.sql..", "org.springframework.jdbc..",
                    "org.springframework.data.jpa..", "jakarta.persistence..", "org.hibernate..");

    @ArchTest
    static final ArchRule loan_application_must_not_retry_methods = noMethods()
            .that().areDeclaredInClassesThat().resideInAPackage("..loanapplication..")
            .should().beAnnotatedWith("org.springframework.retry.annotation.Retryable");

    @ArchTest
    static final ArchRule loan_application_must_not_retry_classes = noClasses()
            .that().resideInAPackage("..loanapplication..")
            .should().beAnnotatedWith("org.springframework.retry.annotation.Retryable");
}
