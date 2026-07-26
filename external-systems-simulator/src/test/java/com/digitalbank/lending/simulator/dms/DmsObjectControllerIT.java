package com.digitalbank.lending.simulator.dms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalEntry;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalService;
import com.digitalbank.lending.simulator.platform.persistence.dms.DmsObjectMetadataStore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.mock.web.MockMultipartFile;

@AutoConfigureMockMvc
class DmsObjectControllerIT extends AbstractSimulatorSpringBootIT {

    private static final String ENDPOINT = "/simulator/v1/dms/objects";
    private static final UUID CORRELATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final Path STORAGE_ROOT = createStorageRoot();
    private static final int FIXTURE_SIZE_BYTES = 13_062;
    private static final String FIXTURE_SHA256 =
            "6d1b6bad8eabe447572aaed33cc1e7d48"
                    + "5c6ec7d2bdd86b85b34db442b772176";


    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DmsObjectMetadataStore metadataStore;

    @Autowired
    private SimulatorCallJournalService journalService;

    @DynamicPropertySource
    static void dmsStorageProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "digital-lending.simulator.dms.storage-root",
                () -> STORAGE_ROOT.toString()
        );
    }

    @BeforeEach
    void clearBinaryStorage() throws IOException {
        clearDirectory(STORAGE_ROOT.resolve("tmp"));
        clearDirectory(STORAGE_ROOT.resolve("objects"));
    }

    @AfterAll
    static void deleteStorageRoot() throws IOException {
        try (Stream<Path> paths = Files.walk(STORAGE_ROOT)) {
            paths.sorted(java.util.Comparator.reverseOrder())
                    .forEach(DmsObjectControllerIT::delete);
        }
    }

    @Test
    void upload_ShouldReturnStoredResponseAndEvidence_WhenRequestIsValid()
            throws Exception {
        byte[] content = fixtureBytes();
        assertThat(content).hasSize(FIXTURE_SIZE_BYTES);
        assertThat(sha256(content)).isEqualTo(FIXTURE_SHA256);

        var mvcResult = mockMvc.perform(
                validRequest(
                        content,
                        "income-proof.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                ).with(bffDmsToken())
        ).andReturn();

        var response = mvcResult.getResponse();
        JsonNode responseJson = objectMapper.readTree(
                response.getContentAsString()
        );
        DmsUploadResponse body = objectMapper.treeToValue(
                responseJson,
                DmsUploadResponse.class
        );

        assertThat(response.getStatus())
                .isEqualTo(HttpStatus.CREATED.value());
        assertThat(fieldNames(responseJson))
                .containsExactlyInAnyOrder(
                        "documentReference",
                        "storageStatus",
                        "checksumSha256",
                        "sizeBytes",
                        "storedAt"
                );
        assertThat(responseJson.has("documentId")).isFalse();
        assertThat(responseJson.has("storageKey")).isFalse();
        assertThat(responseJson.has("ownerCustomerNo")).isFalse();

        assertThat(body.storageStatus()).isEqualTo("STORED");
        assertThat(body.documentReference()).isNotBlank();
        assertThat(body.documentReference().length()).isLessThanOrEqualTo(64);
        assertThat(body.sizeBytes())
                .isEqualTo(FIXTURE_SIZE_BYTES);
        assertThat(body.checksumSha256())
                .matches("[0-9a-f]{64}")
                .isEqualTo(FIXTURE_SHA256);

        assertThat(body.storedAt()).isNotNull();

        DmsObjectMetadata metadata = metadataStore
                .findByReference(body.documentReference())
                .orElseThrow();
        Path finalBinary = STORAGE_ROOT.resolve(metadata.storageKey());

        assertThat(metadata.ownerCustomerNo()).isEqualTo("CIF000001");
        assertThat(metadata.documentType())
                .isEqualTo(DmsDocumentType.INCOME_PROOF);
        assertThat(metadata.originalFileName()).isEqualTo("income-proof.pdf");
        assertThat(metadata.checksumSha256())
                .isEqualTo(body.checksumSha256());
        assertThat(Files.readAllBytes(finalBinary)).isEqualTo(content);
        assertThat(STORAGE_ROOT.resolve("tmp")).isEmptyDirectory();

        assertThat(journalService.listAll())
                .singleElement()
                .satisfies(entry -> assertSuccessJournal(
                        entry,
                        body.documentReference()
                ));
    }

    @ParameterizedTest
    @CsvSource({
            "image/jpeg, IDENTITY_DOCUMENT",
            "image/png, OTHER_SUPPORTING_DOCUMENT"
    })
    void upload_ShouldAcceptAllowedMimeAndDocumentType(
            String contentType,
            String documentType
    ) throws Exception {
        var mvcResult = mockMvc.perform(
                validRequest(
                        new byte[]{1},
                        "document.bin",
                        contentType,
                        documentType
                ).with(bffDmsToken())
        ).andReturn();

        assertThat(mvcResult.getResponse().getStatus())
                .isEqualTo(HttpStatus.CREATED.value());
        assertThat(metadataStore.count()).isEqualTo(1);
        assertThat(journalService.listAll()).hasSize(1);
    }

    @Test
    void upload_ShouldRejectEmptyFileWithoutSideEffect()
            throws Exception {
        var mvcResult = mockMvc.perform(
                validRequest(
                        new byte[0],
                        "income.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                ).with(bffDmsToken())
        ).andReturn();

        assertError(
                mvcResult.getResponse().getStatus(),
                mvcResult.getResponse().getContentAsString(),
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED"
        );
        assertNoSuccessSideEffect();
    }

    @Test
    void upload_ShouldRejectMissingDocumentTypeWithoutSideEffect()
            throws Exception {
        var request = multipart(ENDPOINT)
                .file(new MockMultipartFile(
                        "file",
                        "income.pdf",
                        "application/pdf",
                        new byte[]{1}
                ))
                .file(textPart("ownerCustomerNo", "CIF000001"))
                .header("X-Correlation-ID", CORRELATION_ID)
                .with(bffDmsToken());

        var mvcResult = mockMvc.perform(request).andReturn();

        assertError(
                mvcResult.getResponse().getStatus(),
                mvcResult.getResponse().getContentAsString(),
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED"
        );
        assertNoSuccessSideEffect();
    }

    @Test
    void upload_ShouldStoreOnlyBaseName_WhenFilenameHasPathFragments()
            throws Exception {
        var mvcResult = mockMvc.perform(
                validRequest(
                        new byte[]{1},
                        "C:\\fakepath\\income.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                ).with(bffDmsToken())
        ).andReturn();

        DmsUploadResponse body = objectMapper.readValue(
                mvcResult.getResponse().getContentAsString(),
                DmsUploadResponse.class
        );
        DmsObjectMetadata metadata = metadataStore
                .findByReference(body.documentReference())
                .orElseThrow();

        assertThat(mvcResult.getResponse().getStatus())
                .isEqualTo(HttpStatus.CREATED.value());
        assertThat(metadata.originalFileName()).isEqualTo("income.pdf");
        assertThat(metadata.storageKey())
                .doesNotContain("fakepath", "income.pdf");
    }

    @Test
    void upload_ShouldRejectInvalidDocumentTypeWithoutSideEffect()
            throws Exception {
        var mvcResult = mockMvc.perform(
                validRequest(
                        new byte[]{1},
                        "income.pdf",
                        "application/pdf",
                        "UNKNOWN"
                ).with(bffDmsToken())
        ).andReturn();

        assertError(
                mvcResult.getResponse().getStatus(),
                mvcResult.getResponse().getContentAsString(),
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED"
        );
        assertNoSuccessSideEffect();
    }

    @Test
    void upload_ShouldRejectUnsupportedMimeWithoutSideEffect()
            throws Exception {
        var mvcResult = mockMvc.perform(
                validRequest(
                        new byte[]{1},
                        "notes.txt",
                        "text/plain",
                        "INCOME_PROOF"
                ).with(bffDmsToken())
        ).andReturn();

        assertError(
                mvcResult.getResponse().getStatus(),
                mvcResult.getResponse().getContentAsString(),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "DOCUMENT_TYPE_NOT_SUPPORTED"
        );
        assertNoSuccessSideEffect();
    }

    @Test
    void upload_ShouldRejectOversizeFileWithoutSideEffect()
            throws Exception {
        byte[] oversize = new byte[
                (int) DmsUploadConstraints.MAX_FILE_SIZE_BYTES + 1
                ];

        var mvcResult = mockMvc.perform(
                validRequest(
                        oversize,
                        "large.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                ).with(bffDmsToken())
        ).andReturn();

        assertError(
                mvcResult.getResponse().getStatus(),
                mvcResult.getResponse().getContentAsString(),
                HttpStatus.PAYLOAD_TOO_LARGE,
                "DOCUMENT_TOO_LARGE"
        );
        assertNoSuccessSideEffect();
    }

    @Test
    void upload_ShouldReturnUnauthorizedWithoutSideEffect_WhenTokenIsMissing()
            throws Exception {
        var mvcResult = mockMvc.perform(
                validRequest(
                        new byte[]{1},
                        "income.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                )
        ).andReturn();

        assertThat(mvcResult.getResponse().getStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertNoSuccessSideEffect();
    }

    @Test
    void upload_ShouldReturnForbiddenWithoutSideEffect_WhenScopeIsMissing()
            throws Exception {
        var mvcResult = mockMvc.perform(
                validRequest(
                        new byte[]{1},
                        "income.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                ).with(bffToken("simulator.crm.read"))
        ).andReturn();

        assertThat(mvcResult.getResponse().getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN.value());
        assertNoSuccessSideEffect();
    }

    /**
     * Protects the DMS Soft ACL rule that the upload scope alone is insufficient;
     * the caller must also be the trusted BFF client.
     */
    @Test
    void upload_ShouldReturnForbiddenWithoutSideEffect_WhenCallerIsSaga()
            throws Exception {
        var mvcResult = mockMvc.perform(
                validRequest(
                        new byte[]{1},
                        "income.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                ).with(sagaDmsToken())
        ).andReturn();

        assertThat(mvcResult.getResponse().getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN.value());
        assertNoSuccessSideEffect();
    }

    @Test
    void upload_ShouldRejectMissingFileWithoutSideEffect()
            throws Exception {
        var request = multipart(ENDPOINT)
                .file(textPart(
                        "documentType",
                        "INCOME_PROOF"
                ))
                .file(textPart(
                        "ownerCustomerNo",
                        "CIF000001"
                ))
                .header(
                        "X-Correlation-ID",
                        CORRELATION_ID
                )
                .with(bffDmsToken());

        var mvcResult = mockMvc.perform(request).andReturn();

        assertError(
                mvcResult.getResponse().getStatus(),
                mvcResult.getResponse().getContentAsString(),
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED"
        );
        assertNoSuccessSideEffect();
    }

    @Test
    void upload_ShouldRejectMissingOwnerWithoutSideEffect()
            throws Exception {
        var request = multipart(ENDPOINT)
                .file(new MockMultipartFile(
                        "file",
                        "income.pdf",
                        "application/pdf",
                        new byte[]{1}
                ))
                .file(textPart(
                        "documentType",
                        "INCOME_PROOF"
                ))
                .header(
                        "X-Correlation-ID",
                        CORRELATION_ID
                )
                .with(bffDmsToken());

        var mvcResult = mockMvc.perform(request).andReturn();

        assertError(
                mvcResult.getResponse().getStatus(),
                mvcResult.getResponse().getContentAsString(),
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED"
        );
        assertNoSuccessSideEffect();
    }


    private MockMultipartHttpServletRequestBuilder validRequest(
            byte[] content,
            String fileName,
            String contentType,
            String documentType
    ) {
        MockMultipartHttpServletRequestBuilder request = multipart(ENDPOINT);

        request.file(new MockMultipartFile(
                "file",
                fileName,
                contentType,
                content
        ));
        request.file(textPart("documentType", documentType));
        request.file(textPart("ownerCustomerNo", "CIF000001"));
        request.header("X-Correlation-ID", CORRELATION_ID);

        return request;
    }

    private static MockMultipartFile textPart(
            String name,
            String value
    ) {
        return new MockMultipartFile(
                name,
                "",
                MediaType.TEXT_PLAIN_VALUE,
                value.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static RequestPostProcessor bffDmsToken() {
        return bffToken("simulator.dms.write");
    }

    private static RequestPostProcessor bffToken(String scope) {
        return jwt()
                .jwt(builder -> builder
                        .audience(List.of("external-systems-simulator"))
                        .claim("azp", "lending-bff-gateway")
                        .claim("scope", scope)
                        .subject("lending-bff-gateway")
                )
                .authorities(
                        new SimpleGrantedAuthority("SCOPE_" + scope),
                        new SimpleGrantedAuthority(
                                "CLIENT_lending-bff-gateway"
                        )
                );
    }

    private static RequestPostProcessor sagaDmsToken() {
        return jwt()
                .jwt(builder -> builder
                        .audience(List.of("external-systems-simulator"))
                        .claim("azp", "lending-saga-orchestrator")
                        .claim("scope", "simulator.dms.write")
                        .subject("lending-saga-orchestrator")
                )
                .authorities(
                        new SimpleGrantedAuthority(
                                "SCOPE_simulator.dms.write"
                        ),
                        new SimpleGrantedAuthority(
                                "CLIENT_lending-saga-orchestrator"
                        )
                );
    }

    private void assertNoSuccessSideEffect() throws IOException {
        assertThat(metadataStore.count()).isZero();
        assertThat(journalService.listAll()).isEmpty();
        assertThat(STORAGE_ROOT.resolve("tmp")).isEmptyDirectory();
        assertThat(STORAGE_ROOT.resolve("objects")).isEmptyDirectory();
    }

    private void assertError(
            int actualStatus,
            String responseBody,
            HttpStatus expectedStatus,
            String expectedCode
    ) throws IOException {
        JsonNode json = objectMapper.readTree(responseBody);

        assertThat(actualStatus).isEqualTo(expectedStatus.value());
        assertThat(json.path("error").path("code").asText())
                .isEqualTo(expectedCode);
        assertThat(responseBody)
                .doesNotContain(
                        "storageKey",
                        STORAGE_ROOT.toString(),
                        "DmsStorageException",
                        "DataIntegrityViolationException"
                );
    }

    private static void assertSuccessJournal(
            SimulatorCallJournalEntry entry,
            String documentReference
    ) {
        assertThat(entry.callName()).isEqualTo("DMS_UPLOAD");
        assertThat(entry.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(entry.operationId()).isEqualTo(documentReference);
        assertThat(entry.resultStatus()).isEqualTo("SUCCESS");
        assertThat(entry.detail()).isNull();
    }

    private static byte[] fixtureBytes() throws IOException {
        ClassPathResource resource = new ClassPathResource(
                "fixtures/dms/income-proof.pdf"
        );
        try (InputStream input = resource.getInputStream()) {
            return input.readAllBytes();
        }
    }

    private static String sha256(byte[] content)
            throws NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(digest.digest(content));
    }

    private static List<String> fieldNames(JsonNode json) {
        List<String> names = new ArrayList<>();
        json.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static Path createStorageRoot() {
        try {
            return Files.createTempDirectory("dms-controller-it-");
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static void clearDirectory(Path directory) throws IOException {
        Files.createDirectories(directory);
        try (Stream<Path> paths = Files.list(directory)) {
            for (Path path : paths.toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static void delete(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not delete test storage path",
                    exception
            );
        }
    }
}
