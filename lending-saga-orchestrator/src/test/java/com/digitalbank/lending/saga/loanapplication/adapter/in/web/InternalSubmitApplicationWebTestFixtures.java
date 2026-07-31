package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Provides stable request data and builders for internal submit web tests.
 *
 * <p>The helper contains no assertions or behavioral test cases. Those stay
 * in the specialized test classes so a reader can find each protected rule
 * from the class name.</p>
 */
final class InternalSubmitApplicationWebTestFixtures {

    static final String PATH = "/internal/v1/loan-applications";
    static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";
    static final String IDEMPOTENCY_KEY = "22222222-2222-4222-8222-222222222222";
    static final String CUSTOMER_SUBJECT = "customer-user-001";
    static final String CIF_CODE = "CIF000001";
    static final String REQUEST_HASH =
            "dd7e85c3537d64165da8462e7736e2c1"
                    + "118599a92ae602645332ba8b66a3fa5d";
    static final String INVALID_SERVICE_TOKEN = "invalid-service-token";

    private InternalSubmitApplicationWebTestFixtures() {
    }

    /**
     * Creates a JSON body from raw scalar values.
     *
     * <p>Raw JSON values let strict parsing tests represent a number, a
     * quoted string, a decimal, or a missing field without a serializer
     * changing the intended input.</p>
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
                document("DMS-OBJ-7c090f3c3fea4b58"));
    }

    static String validBodyWithWhitespace() {
        return body(
                validProductField(),
                "50000000",
                "24",
                "  Chi    tiêu cá nhân  ",
                "  ACC-000001  ",
                documents(1));
    }

    static MockHttpServletRequestBuilder authorizedRequest(
            String body,
            String idempotencyKey) {
        return request(body, idempotencyKey)
                .with(jwt().jwt(InternalSubmitApplicationWebTestFixtures::bffServiceJwt));
    }

    static MockHttpServletRequestBuilder request(String body, String idempotencyKey) {
        return request(body, idempotencyKey, CUSTOMER_SUBJECT);
    }

    static MockHttpServletRequestBuilder request(
            String body,
            String idempotencyKey,
            String customerSubject) {
        MockHttpServletRequestBuilder request = post(PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header(CorrelationContext.HEADER_NAME, CORRELATION_ID)
                .header(InternalSubmitApplicationController.CUSTOMER_CIF_HEADER, CIF_CODE)
                .content(body);

        if (customerSubject != null) {
            request.header(
                    InternalSubmitApplicationController.CUSTOMER_SUBJECT_HEADER,
                    customerSubject);
        }
        if (idempotencyKey != null) {
            request.header(
                    InternalSubmitApplicationController.IDEMPOTENCY_KEY_HEADER,
                    idempotencyKey);
        }
        return request;
    }

    static MockHttpServletRequestBuilder requestWithTrustedContext(
            String customerSubject,
            String cifCode) {
        return post(PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header(CorrelationContext.HEADER_NAME, CORRELATION_ID)
                .header(
                        InternalSubmitApplicationController.IDEMPOTENCY_KEY_HEADER,
                        IDEMPOTENCY_KEY)
                .header(
                        InternalSubmitApplicationController.CUSTOMER_SUBJECT_HEADER,
                        customerSubject)
                .header(InternalSubmitApplicationController.CUSTOMER_CIF_HEADER, cifCode)
                .content(validBody())
                .with(jwt().jwt(InternalSubmitApplicationWebTestFixtures::bffServiceJwt));
    }

    static LogicalIdempotencyKey logicalKey() {
        return new LogicalIdempotencyKey(
                CUSTOMER_SUBJECT,
                IdempotencyOperationType.SUBMIT_APPLICATION,
                UUID.fromString(IDEMPOTENCY_KEY));
    }

    static Jwt.Builder bffServiceJwt(Jwt.Builder builder) {
        return builder
                .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                .audience(List.of("lending-saga-orchestrator"))
                .claim("azp", "lending-bff-gateway")
                .claim("scope", "lending.saga.invoke");
    }

    static Jwt.Builder customerJwt(Jwt.Builder builder) {
        return builder
                .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                .subject(CUSTOMER_SUBJECT)
                .audience(List.of("lending-bff-gateway"))
                .claim("cifCode", CIF_CODE)
                .claim("scope", "lending.application.submit");
    }

    static Consumer<Jwt.Builder> wrongAudienceServiceJwt() {
        return builder -> bffServiceJwt(builder).audience(List.of("lending-bff-gateway"));
    }

    static Consumer<Jwt.Builder> wrongAuthorizedPartyServiceJwt() {
        return builder -> bffServiceJwt(builder).claim("azp", "unknown-client");
    }

    static Consumer<Jwt.Builder> wrongScopeServiceJwt() {
        return builder -> bffServiceJwt(builder).claim("scope", "lending.dashboard.read");
    }
}
