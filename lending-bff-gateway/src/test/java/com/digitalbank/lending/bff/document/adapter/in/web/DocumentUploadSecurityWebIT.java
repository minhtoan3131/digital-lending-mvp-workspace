package com.digitalbank.lending.bff.document.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.document.application.DocumentStoragePort;
import com.digitalbank.lending.bff.platform.error.ApiErrorResponse;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;


/**
 * Protects the exact security boundary of the document upload endpoint.
 *
 * <p>Only an authenticated Customer Token with
 * {@code lending.document.upload} may call the exact POST path. Missing scope,
 * other methods, and child paths must be denied before the storage port is
 * invoked.</p>
 */
class DocumentUploadSecurityWebIT
        extends AbstractBffWebIntegrationTest {

    private static final String ENDPOINT = "/api/v1/documents";
    private static final String CORRELATION_HEADER = "X-Correlation-ID";
    private static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private DocumentStoragePort storagePort;

    @Test
    void upload_withoutToken_shouldReturnUnauthorizedWithoutCallingPort()
            throws Exception {
        var response = mockMvc.perform(validRequest())
                .andReturn()
                .getResponse();

        assertError(
                response.getContentAsString(),
                response.getStatus(),
                HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED"
        );
        then(storagePort).should(never()).store(any());
    }

    @Test
    void upload_withoutUploadScope_shouldReturnForbiddenWithoutCallingPort()
            throws Exception {
        var response = mockMvc.perform(
                validRequest().with(
                        SecurityTestUtils.validCustomerJwt(
                                "lending.dashboard.read"
                        )
                )
        ).andReturn().getResponse();

        assertError(
                response.getContentAsString(),
                response.getStatus(),
                HttpStatus.FORBIDDEN,
                "FORBIDDEN"
        );
        then(storagePort).should(never()).store(any());
    }

    @Test
    void get_onUploadPath_shouldRemainDenied()
            throws Exception {
        var response = mockMvc.perform(
                get(ENDPOINT)
                        .header(CORRELATION_HEADER, CORRELATION_ID)
                        .with(SecurityTestUtils.validCustomerJwt(
                                "lending.document.upload"
                        ))
        ).andReturn().getResponse();

        assertError(
                response.getContentAsString(),
                response.getStatus(),
                HttpStatus.FORBIDDEN,
                "FORBIDDEN"
        );
        then(storagePort).should(never()).store(any());
    }

    @Test
    void post_onChildPath_shouldRemainDenied()
            throws Exception {
        MockMultipartHttpServletRequestBuilder request =
                multipart(ENDPOINT + "/anything");
        request.header(CORRELATION_HEADER, CORRELATION_ID);
        request.with(SecurityTestUtils.validCustomerJwt(
                "lending.document.upload"
        ));

        var response = mockMvc.perform(request)
                .andReturn()
                .getResponse();

        assertError(
                response.getContentAsString(),
                response.getStatus(),
                HttpStatus.FORBIDDEN,
                "FORBIDDEN"
        );
        then(storagePort).should(never()).store(any());
    }

    private static MockMultipartHttpServletRequestBuilder validRequest() {
        MockMultipartHttpServletRequestBuilder request =
                multipart(ENDPOINT);
        request.file(new MockMultipartFile(
                "file",
                "income-proof.pdf",
                "application/pdf",
                new byte[]{1}
        ));
        request.file(new MockMultipartFile(
                "documentType",
                "",
                MediaType.TEXT_PLAIN_VALUE,
                "INCOME_PROOF".getBytes(StandardCharsets.UTF_8)
        ));
        request.header(CORRELATION_HEADER, CORRELATION_ID);
        return request;
    }

    private void assertError(
            String responseContent,
            int actualStatus,
            HttpStatus expectedStatus,
            String expectedCode
    ) throws Exception {
        ApiErrorResponse body = objectMapper.readValue(
                responseContent,
                ApiErrorResponse.class
        );

        assertThat(actualStatus).isEqualTo(expectedStatus.value());
        assertThat(body.error().code()).isEqualTo(expectedCode);
        assertThat(body.error().retryable()).isFalse();
        assertThat(body.meta().correlationId())
                .isEqualTo(CORRELATION_ID);
    }
}
