package com.digitalbank.lending.saga.platform.correlation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Tests correlation ID resolving rules.
 *
 * <p>These tests prove that Saga reuses an incoming correlation ID only when
 * it is a canonical UUID v4 value.
 *
 * <p>When the incoming value is missing or invalid, Saga must create a new
 * UUID v4 value so the request can still be traced.
 */
class CorrelationIdResolverTest {

    private final CorrelationIdResolver resolver = new CorrelationIdResolver();

    /**
     * Checks that a valid canonical UUID v4 correlation ID is reused.
     */
    @Test
    void resolver_ShouldReuseCorrelationId_WhenCandidateIsCanonicalUuidV4() {
        String correlationId = "11111111-1111-4111-8111-111111111111";

        String resolved = resolver.resolve(correlationId);

        assertThat(resolved).isEqualTo(correlationId);
    }

    /**
     * Checks that a new UUID v4 value is created when the incoming value is
     * missing.
     */
    @Test
    void resolver_ShouldCreateNewUuidV4_WhenCandidateIsMissing() {
        String resolved = resolver.resolve(null);

        assertThat(resolver.isCanonicalUuidV4(resolved)).isTrue();
    }

    /**
     * Checks that an invalid incoming value is ignored and replaced.
     */
    @Test
    void resolver_ShouldCreateNewUuidV4_WhenCandidateIsInvalid() {
        String resolved = resolver.resolve("not-a-uuid");

        assertThat(resolver.isCanonicalUuidV4(resolved)).isTrue();
        assertThat(resolved).isNotEqualTo("not-a-uuid");
    }

    /**
     * Checks that UUID values with a version other than 4 are rejected.
     */
    @Test
    void isCanonicalUuidV4_ShouldReturnFalse_WhenCandidateIsNotVersionFourUuid() {
        assertThat(resolver.isCanonicalUuidV4("11111111-1111-1111-8111-111111111111"))
                .isFalse();
    }
}