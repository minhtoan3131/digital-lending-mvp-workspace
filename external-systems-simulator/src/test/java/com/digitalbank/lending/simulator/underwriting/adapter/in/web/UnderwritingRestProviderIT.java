package com.digitalbank.lending.simulator.underwriting.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalEntry;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Protects the exact REST, security, correlation, fixture, and journal
 * contracts of the AML, CIC, and eKYC Simulator providers.
 */
@AutoConfigureMockMvc
class UnderwritingRestProviderIT extends AbstractSimulatorSpringBootIT {

    private static final String APPLICATION_ID =
            "dc922f8f-e9b8-46e9-99a8-b632058a1c18";
    private static final String EXECUTION_ID =
            "8bc1ad37-a0b4-46b1-a719-3864d55f406a";
    private static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SimulatorCallJournalService journalService;

    @Autowired
    private SimulatorFaultProfileService faultProfileService;

    @ParameterizedTest
    @MethodSource("baselineCases")
    void provider_ShouldReturnExactResponseAndJournal_WhenRequestIsValid(ProviderCase provider)
            throws Exception {
        var result = mockMvc.perform(
                request(provider, provider.requestBody(), CORRELATION_ID)
                        .with(sagaToken(provider.scope()))
        ).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(result.getResponse().getContentType())
                .startsWith(MediaType.APPLICATION_JSON_VALUE);
        assertThat(json(result.getResponse().getContentAsString()))
                .isEqualTo(json(provider.expectedResponse()));

        assertThat(journalService.listAll())
                .singleElement()
                .satisfies(entry -> assertJournal(entry, provider));
    }

    @Test
    void aml_ShouldReturnHardHitAndRejectedJournal_WhenHardHitProfileIsActive()
            throws Exception {
        faultProfileService.set("AML_HARD_HIT");
        ProviderCase aml = amlCase();

        var result = mockMvc.perform(
                request(aml, aml.requestBody(), CORRELATION_ID)
                        .with(sagaToken(aml.scope()))
        ).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(json(result.getResponse().getContentAsString())).isEqualTo(json("""
                {
                  "screeningCaseId": "AML-UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-AML",
                  "screeningStatus": "COMPLETED",
                  "matchGrade": "HARD_HIT"
                }
                """));

        assertThat(journalService.listAll())
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.callName()).isEqualTo("AML_SCREEN");
                    assertThat(entry.resultStatus()).isEqualTo("BUSINESS_REJECTED");
                    assertThat(entry.detail()).isEqualTo("AML_HARD_HIT");
                });
    }

    @ParameterizedTest
    @MethodSource("baselineCases")
    void provider_ShouldRejectUnknownFieldWithoutJournal(ProviderCase provider) throws Exception {
        String body = provider.requestBody().replace(
                "\n}",
                ",\n  \"unexpected\": \"must be rejected\"\n}"
        );

        var result = mockMvc.perform(
                request(provider, body, CORRELATION_ID).with(sagaToken(provider.scope()))
        ).andReturn();

        assertValidationFailure(
                result.getResponse().getStatus(),
                result.getResponse().getContentAsString()
        );
    }

    @ParameterizedTest
    @MethodSource("baselineCases")
    void provider_ShouldRejectMissingFieldsWithoutJournal(ProviderCase provider) throws Exception {
        var result = mockMvc.perform(
                request(provider, "{}", CORRELATION_ID).with(sagaToken(provider.scope()))
        ).andReturn();

        assertValidationFailure(
                result.getResponse().getStatus(),
                result.getResponse().getContentAsString()
        );
    }

    @ParameterizedTest
    @MethodSource("baselineCases")
    void provider_ShouldRejectInvalidCorrelationWithoutJournal(ProviderCase provider)
            throws Exception {
        var result = mockMvc.perform(
                request(provider, provider.requestBody(), "not-a-uuid")
                        .with(sagaToken(provider.scope()))
        ).andReturn();

        assertValidationFailure(
                result.getResponse().getStatus(),
                result.getResponse().getContentAsString()
        );
    }

    @ParameterizedTest
    @MethodSource("baselineCases")
    void provider_ShouldRejectInvalidOperationReferenceWithoutJournal(ProviderCase provider)
            throws Exception {
        String body = provider.requestBody().replace("UW-" + EXECUTION_ID, "INVALID");

        var result = mockMvc.perform(
                request(provider, body, CORRELATION_ID).with(sagaToken(provider.scope()))
        ).andReturn();

        assertValidationFailure(
                result.getResponse().getStatus(),
                result.getResponse().getContentAsString()
        );
    }

    @ParameterizedTest
    @MethodSource("baselineCases")
    void provider_ShouldRejectMissingCorrelationWithoutJournal(ProviderCase provider)
            throws Exception {
        var result = mockMvc.perform(
                post(provider.endpoint())
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content(provider.requestBody())
                        .with(sagaToken(provider.scope()))
        ).andReturn();

        assertValidationFailure(
                result.getResponse().getStatus(),
                result.getResponse().getContentAsString()
        );
    }

    @ParameterizedTest
    @MethodSource("baselineCases")
    void provider_ShouldRejectUnsupportedMediaTypeWithoutJournal(ProviderCase provider)
            throws Exception {
        var result = mockMvc.perform(
                post(provider.endpoint())
                        .contentType(MediaType.TEXT_PLAIN)
                        .accept(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-ID", CORRELATION_ID)
                        .content(provider.requestBody())
                        .with(sagaToken(provider.scope()))
        ).andReturn();

        assertThat(result.getResponse().getStatus())
                .isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE.value());
        assertThat(journalService.listAll()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("baselineCases")
    void provider_ShouldReturnUnauthorizedWithoutJournal_WhenTokenIsMissing(ProviderCase provider)
            throws Exception {
        var result = mockMvc.perform(
                request(provider, provider.requestBody(), CORRELATION_ID)
        ).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(journalService.listAll()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("baselineCases")
    void provider_ShouldReturnForbiddenWithoutJournal_WhenExactScopeIsMissing(ProviderCase provider)
            throws Exception {
        var result = mockMvc.perform(
                request(provider, provider.requestBody(), CORRELATION_ID)
                        .with(sagaToken("simulator.crm.read"))
        ).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        assertThat(journalService.listAll()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("baselineCases")
    void provider_ShouldReturnForbiddenWithoutJournal_WhenCallerIsNotSaga(ProviderCase provider)
            throws Exception {
        var result = mockMvc.perform(
                request(provider, provider.requestBody(), CORRELATION_ID)
                        .with(serviceToken("lending-bff-gateway", provider.scope()))
        ).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        assertThat(journalService.listAll()).isEmpty();
    }

    private void assertValidationFailure(int status, String responseBody) throws Exception {
        assertThat(status).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(json(responseBody).path("error").path("code").asText())
                .isEqualTo("REQUEST_VALIDATION_FAILED");
        assertThat(journalService.listAll()).isEmpty();
    }

    private static void assertJournal(SimulatorCallJournalEntry entry, ProviderCase provider) {
        assertThat(entry.callName()).isEqualTo(provider.callName());
        assertThat(entry.correlationId()).isEqualTo(UUID.fromString(CORRELATION_ID));
        assertThat(entry.operationId()).isEqualTo(provider.operationId());
        assertThat(entry.resultStatus()).isEqualTo("SUCCESS");
        assertThat(entry.detail()).isEqualTo(provider.detail());
        assertThat(entry.detail()).doesNotContain("CIF000001", "Bearer", "eyJ");
    }

    private MockHttpServletRequestBuilder request(
            ProviderCase provider,
            String body,
            String correlationId
    ) {
        return post(provider.endpoint())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("X-Correlation-ID", correlationId)
                .content(body);
    }

    private JsonNode json(String value) throws Exception {
        return objectMapper.readTree(value);
    }

    private static RequestPostProcessor sagaToken(String scope) {
        return serviceToken("lending-saga-orchestrator", scope);
    }

    private static RequestPostProcessor serviceToken(String clientId, String scope) {
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(builder -> builder
                        .audience(List.of("external-systems-simulator"))
                        .claim("azp", clientId)
                        .claim("scope", scope)
                        .subject(clientId)
                )
                .authorities(
                        new SimpleGrantedAuthority("SCOPE_" + scope),
                        new SimpleGrantedAuthority("CLIENT_" + clientId)
                );
    }

    private static ProviderCase amlCase() {
        return baselineCases()
                .filter(c -> "AML_SCREEN".equals(c.callName()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("AML case not found in baselineCases"));
    }

    private static Stream<ProviderCase> baselineCases() {
        return Stream.of(
                new ProviderCase(
                        "/simulator/v1/aml/screening-cases",
                        "simulator.aml.invoke",
                        """
                        {
                          "screeningRequestId": "UW-%s-AML",
                          "applicationReference": "%s",
                          "customerReference": "CIF000001"
                        }
                        """.formatted(EXECUTION_ID, APPLICATION_ID),
                        """
                        {
                          "screeningCaseId": "AML-UW-%s-AML",
                          "screeningStatus": "COMPLETED",
                          "matchGrade": "NO_MATERIAL_MATCH"
                        }
                        """.formatted(EXECUTION_ID),
                        "AML_SCREEN",
                        "UW-" + EXECUTION_ID + "-AML",
                        "BASELINE_CLEAR"
                ),
                new ProviderCase(
                        "/simulator/v1/cic/credit-reports",
                        "simulator.cic.invoke",
                        """
                        {
                          "inquiryRequestId": "UW-%s-CIC",
                          "applicationReference": "%s",
                          "customerReference": "CIF000001"
                        }
                        """.formatted(EXECUTION_ID, APPLICATION_ID),
                        """
                        {
                          "creditReportId": "CIC-UW-%s-CIC",
                          "reportStatus": "AVAILABLE",
                          "creditAssessment": "ELIGIBLE"
                        }
                        """.formatted(EXECUTION_ID),
                        "CIC_INQUIRY",
                        "UW-" + EXECUTION_ID + "-CIC",
                        "BASELINE_ELIGIBLE"
                ),
                new ProviderCase(
                        "/simulator/v1/ekyc/verification-cases",
                        "simulator.ekyc.invoke",
                        """
                        {
                          "verificationRequestId": "UW-%s-EKYC",
                          "applicationReference": "%s",
                          "customerReference": "CIF000001"
                        }
                        """.formatted(EXECUTION_ID, APPLICATION_ID),
                        """
                        {
                          "verificationCaseId": "EKYC-UW-%s-EKYC",
                          "verificationStatus": "VERIFIED"
                        }
                        """.formatted(EXECUTION_ID),
                        "EKYC_VERIFY",
                        "UW-" + EXECUTION_ID + "-EKYC",
                        "BASELINE_VERIFIED"
                )
        );
    }

    private record ProviderCase(
            String endpoint,
            String scope,
            String requestBody,
            String expectedResponse,
            String callName,
            String operationId,
            String detail
    ) {
    }
}