package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationPort;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractCommand;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractUseCase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.OffsetDateTime;

/**
 * Shares real Saga persistence and web wiring for contract hardening tests.
 *
 * <p>Only token decoding and OTP verification are controlled. The inherited
 * base owns the PostgreSQL container and cleans rows before each test. Tests
 * must not open a test transaction or print signing request bodies.</p>
 */
@Timeout(30)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
abstract class AbstractContractSigningIT extends AbstractSagaWebIT {

    static final UUID APPLICATION_ID = UUID.fromString("dc922f8f-e9b8-46e9-99a8-b632058a1c18");
    static final UUID OTHER_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    static final UUID MISSING_ID = UUID.fromString("99999999-9999-4999-8999-999999999999");
    static final UUID CORRELATION_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    static final String SUBJECT = "customer-w6-a";
    static final String CIF = "CIF000001";
    static final String OTHER_SUBJECT = "customer-w6-b";
    static final String OTHER_CIF = "CIF000002";
    static final String OTP = "123456";
    static final Instant CREATED_AT = Instant.parse("2026-08-21T03:00:00Z");

    @Autowired
    LoanApplicationStore store;

    @Autowired
    SignLoanContractUseCase signUseCase;

    @Autowired
    GetLoanApplicationUseCase getUseCase;

    @Autowired
    ObjectMapper objectMapper;

    @MockitoBean(name = "sagaJwtDecoder")
    JwtDecoder jwtDecoder;

    @MockitoBean
    ContractOtpVerificationPort otpVerifier;

    @BeforeEach
    void configureVerifier() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        given(otpVerifier.verify(anyString())).willReturn(true);
    }

    /** Seeds canonical state without running the independent submit/underwriting workflow. */
    static LoanApplicationData application(
            UUID applicationId,
            String subject,
            String cif,
            LoanApplicationStatus status) {
        Long approvedAmount = status == LoanApplicationStatus.APPROVED ? 50_000_000L : null;
        return new LoanApplicationData(applicationId, subject, cif, "CONSUMER_CASH_LOAN_V1",
                50_000_000L, approvedAmount, "VND", 24, "Personal expenses", "ACC-W6-001",
                status, false, null, null, CREATED_AT, 0, CREATED_AT, CREATED_AT,
                List.of(new LoanDocumentReferenceData("DMS-OBJ-" + applicationId,
                        LoanDocumentType.INCOME_PROOF, CREATED_AT)));
    }

    LoanApplicationData seedApproved() {
        return store.insert(application(
                APPLICATION_ID, SUBJECT, CIF, LoanApplicationStatus.APPROVED));
    }

    LoanApplicationData reload() {
        return store.findOwnedById(APPLICATION_ID, SUBJECT, CIF).orElseThrow();
    }

    static SignLoanContractCommand command(String version) {
        return new SignLoanContractCommand(
                APPLICATION_ID, SUBJECT, CIF, CORRELATION_ID, version, OTP);
    }

    static MockHttpServletRequestBuilder readRequest(UUID id, String subject, String cif) {
        return authorized(get(path(id)), subject, cif);
    }

    static MockHttpServletRequestBuilder signRequest(
            UUID id,
            String subject,
            String cif,
            String version,
            String otp) {
        return authorized(post(path(id) + "/contract-signatures"), subject, cif)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("""
                        {"contractVersion":"%s","otpCode":"%s"}
                        """.formatted(version, otp));
    }

    private static String path(UUID id) {
        return "/internal/v1/loan-applications/" + id;
    }

    private static MockHttpServletRequestBuilder authorized(
            MockHttpServletRequestBuilder request,
            String subject,
            String cif) {
        return request.header("X-Customer-Subject", subject)
                .header("X-Customer-Cif-Code", cif)
                .header("X-Correlation-ID", CORRELATION_ID.toString())
                .with(jwt().jwt(token -> token
                        .subject("service-account-lending-bff-gateway")
                        .audience(List.of("lending-saga-orchestrator"))
                        .claim("azp", "lending-bff-gateway")
                        .claim("scope", "lending.saga.invoke")));
    }

    /**
     * Loads committed audit rows in deterministic creation order.
     */
    List<SecurityAuditRow> auditRows() {
        return jdbcTemplate.query(
                """
                SELECT event_type,
                       principal_type,
                       principal_id,
                       action,
                       resource_type,
                       resource_id,
                       outcome,
                       reason_code,
                       correlation_id,
                       evidence_reference,
                       payload::text AS payload,
                       created_at
                FROM security_audit_event
                ORDER BY created_at, security_audit_event_id
                """,
                (resultSet, rowNumber) -> new SecurityAuditRow(
                        resultSet.getString("event_type"),
                        resultSet.getString("principal_type"),
                        resultSet.getString("principal_id"),
                        resultSet.getString("action"),
                        resultSet.getString("resource_type"),
                        resultSet.getObject("resource_id", UUID.class),
                        resultSet.getString("outcome"),
                        resultSet.getString("reason_code"),
                        resultSet.getObject("correlation_id", UUID.class),
                        resultSet.getString("evidence_reference"),
                        resultSet.getString("payload"),
                        resultSet.getObject(
                                "created_at",
                                OffsetDateTime.class).toInstant()));
    }

    long auditCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_event",
                Long.class);
        return count == null ? 0 : count;
    }

    /**
     * Read-only test projection for committed canonical audit evidence.
     */
    record SecurityAuditRow(
            String eventType,
            String principalType,
            String principalId,
            String action,
            String resourceType,
            UUID resourceId,
            String outcome,
            String reasonCode,
            UUID correlationId,
            String evidenceReference,
            String payload,
            Instant createdAt) {
    }

}
