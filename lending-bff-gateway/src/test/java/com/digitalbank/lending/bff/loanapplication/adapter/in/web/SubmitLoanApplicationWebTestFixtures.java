package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationResult;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Provides stable request and response fixtures for public submit web tests.
 *
 * <p>The helper owns only reusable test data and builders. Behavioral cases
 * stay in their specialized test classes so each protected rule remains easy
 * to find.</p>
 */
final class SubmitLoanApplicationWebTestFixtures {

    static final String PATH = "/api/v1/loan-applications";
    static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";
    static final String IDEMPOTENCY_KEY =
            "22222222-2222-4222-8222-222222222222";
    static final UUID APPLICATION_ID = UUID.fromString(
            "33333333-3333-4333-8333-333333333333");
    static final Instant SUBMITTED_AT =
            Instant.parse("2026-07-29T10:15:30Z");

    private SubmitLoanApplicationWebTestFixtures() {
    }

    /**
     * Creates a request body from raw JSON scalar values.
     *
     * <p>Raw scalar text lets strict JSON tests represent numbers, decimals,
     * strings, and omitted values without a Java serializer correcting them.</p>
     */
    static String body(
            String productField,
            String amountJson,
            String termJson,
            String purpose,
            String accountId,
            String documentsJson) {
        return """
                {
                  %s
                  "requestedAmount": %s,
                  "termMonths": %s,
                  "loanPurpose": "%s",
                  "settlementAccountId": "%s",
                  "documents": [%s]
                }
                """.formatted(
                productField,
                amountJson,
                termJson,
                purpose,
                accountId,
                documentsJson);
    }

    static String validProductField() {
        return "\"productCode\": \"CONSUMER_CASH_LOAN_V1\",";
    }

    static String documents(int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> document("DMS-OBJ-%02d".formatted(index)))
                .collect(Collectors.joining(","));
    }

    static String document(String documentId) {
        return """
                {
                  "documentId": "%s",
                  "documentType": "INCOME_PROOF"
                }
                """.formatted(documentId);
    }

    static String validBody() {
        return body(
                validProductField(),
                "50000000",
                "24",
                "Chi tiêu cá nhân",
                "ACC-000001",
                documents(1));
    }

    static String validBodyWithWhitespace() {
        return body(
                validProductField(),
                "50000000",
                "24",
                "  Chi    tiêu cá nhân  ",
                " ACC-000001 ",
                document(" DMS-OBJ-7c090f3c3fea4b58 "));
    }

    static MockHttpServletRequestBuilder authorizedRequest(
            String body,
            String idempotencyKey) {
        return request(body, idempotencyKey)
                .with(SecurityTestUtils.validCustomerJwt(
                        "lending.application.submit"));
    }

    static MockHttpServletRequestBuilder request(String body, String idempotencyKey) {
        MockHttpServletRequestBuilder request = post(PATH)
                .header("X-Correlation-ID", CORRELATION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);

        if (idempotencyKey != null) {
            request.header("X-Idempotency-Key", idempotencyKey);
        }
        return request;
    }

    static SubmitLoanApplicationResult result(boolean replayed) {
        return new SubmitLoanApplicationResult(
                APPLICATION_ID,
                SubmitLoanApplicationResult.ApplicationStatus.PENDING_EVALUATION,
                SUBMITTED_AT,
                replayed);
    }
}
