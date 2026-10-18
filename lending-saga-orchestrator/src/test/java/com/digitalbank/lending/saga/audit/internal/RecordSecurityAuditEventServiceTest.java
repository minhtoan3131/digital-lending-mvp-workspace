package com.digitalbank.lending.saga.audit.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventCommand;
import com.digitalbank.lending.saga.audit.api.SecurityAuditAction;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEvent;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventStorePort;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditOutcome;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPersistenceException;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPrincipalType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditReasonCode;
import com.digitalbank.lending.saga.audit.api.SecurityAuditResourceType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * Protects deterministic event creation, one-attempt failure handling,
 * and safe post-transaction logging with a stateful fake store.
 */
@ExtendWith(OutputCaptureExtension.class)
class RecordSecurityAuditEventServiceTest {

    private static final UUID EVENT_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID RESOURCE_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID CORRELATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final String PRINCIPAL_ID = "customer-user-001";
    private static final String PRIVATE_FAILURE = "PRIVATE_DATABASE_FAILURE";
    private static final Instant CREATED_AT =
            Instant.parse("2026-10-18T03:00:00Z");
    private static final Clock CLOCK =
            Clock.fixed(CREATED_AT, ZoneOffset.UTC);

    @Test
    void record_ShouldAppendExactEventAndLogSafeOutcome_WhenStoreSucceeds(
            CapturedOutput output) {
        RecordingSecurityAuditStore store = new RecordingSecurityAuditStore();
        RecordSecurityAuditEventService service = service(store);

        service.record(command());

        SecurityAuditEvent expected = new SecurityAuditEvent(
                EVENT_ID,
                SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                SecurityAuditPrincipalType.CUSTOMER,
                PRINCIPAL_ID,
                SecurityAuditAction.READ_APPLICATION,
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                SecurityAuditOutcome.REJECTED,
                SecurityAuditReasonCode.OWNERSHIP_MISMATCH,
                CORRELATION_ID,
                null,
                Map.of(),
                CREATED_AT);

        assertThat(store.events()).containsExactly(expected);
        assertThat(store.appendAttempts()).isEqualTo(1);
        assertThat(output.getAll())
                .contains("operation=SECURITY_AUDIT outcome=RECORDED")
                .contains("eventType=RESOURCE_OWNERSHIP_VIOLATION")
                .contains("correlationId=" + CORRELATION_ID);
        assertNoSensitiveText(output.getAll());
    }

    @Test
    void record_ShouldCanonicalizeFailureWithoutRetryOrSuccessLog_WhenStoreFails(
            CapturedOutput output) {
        RecordingSecurityAuditStore store = new RecordingSecurityAuditStore();
        store.failWith(new DataAccessResourceFailureException(
                PRIVATE_FAILURE + PRINCIPAL_ID));
        RecordSecurityAuditEventService service = service(store);

        assertThatThrownBy(() -> service.record(command()))
                .isInstanceOf(SecurityAuditPersistenceException.class)
                .hasMessage(
                        "The required security audit event could not be recorded.")
                .hasCauseInstanceOf(DataAccessResourceFailureException.class);

        assertThat(store.appendAttempts()).isEqualTo(1);
        assertThat(store.events()).isEmpty();
        assertThat(output.getAll()).doesNotContain("operation=SECURITY_AUDIT");
        assertNoSensitiveText(output.getAll());
    }

    @Test
    void record_ShouldRejectNullCommandWithoutAppend_WhenCommandIsMissing() {
        RecordingSecurityAuditStore store = new RecordingSecurityAuditStore();

        assertThatThrownBy(() -> service(store).record(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("command must not be null");

        assertThat(store.appendAttempts()).isZero();
    }

    private static RecordSecurityAuditEventService service(
            RecordingSecurityAuditStore store) {
        return new RecordSecurityAuditEventService(
                new SecurityAuditTransaction(store),
                () -> EVENT_ID,
                CLOCK);
    }

    private static RecordSecurityAuditEventCommand command() {
        return new RecordSecurityAuditEventCommand(
                SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                SecurityAuditPrincipalType.CUSTOMER,
                PRINCIPAL_ID,
                SecurityAuditAction.READ_APPLICATION,
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                SecurityAuditOutcome.REJECTED,
                SecurityAuditReasonCode.OWNERSHIP_MISMATCH,
                CORRELATION_ID);
    }

    /**
     * Fails the test with a safe description instead of printing secret fixtures.
     */
    private static void assertNoSensitiveText(String text) {
        boolean found = List.of(
                        PRINCIPAL_ID,
                        RESOURCE_ID.toString(),
                        PRIVATE_FAILURE)
                .stream()
                .anyMatch(text::contains);
        assertThat(found)
                .as("Sensitive audit data must not appear in logs")
                .isFalse();
    }

    /**
     * Records observable state so tests can verify append count and exact data.
     */
    private static final class RecordingSecurityAuditStore
            implements SecurityAuditEventStorePort {

        private final List<SecurityAuditEvent> events = new ArrayList<>();
        private RuntimeException failure;
        private int appendAttempts;

        @Override
        public void append(SecurityAuditEvent event) {
            appendAttempts++;
            if (failure != null) {
                throw failure;
            }
            events.add(event);
        }

        void failWith(RuntimeException failure) {
            this.failure = failure;
        }

        List<SecurityAuditEvent> events() {
            return List.copyOf(events);
        }

        int appendAttempts() {
            return appendAttempts;
        }
    }
}
