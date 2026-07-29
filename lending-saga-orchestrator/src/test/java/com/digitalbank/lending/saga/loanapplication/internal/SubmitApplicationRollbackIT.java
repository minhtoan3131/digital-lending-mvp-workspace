package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationAcceptance;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.SubmitDocumentCommand;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/**
 * Proves that a snapshot failure rolls back every W2 database write.
 *
 * <p>The failing codec is injected at the application boundary. PostgreSQL is
 * then queried after the real transaction returns with an exception.</p>
 */
@Import(SubmitApplicationRollbackIT.FailingSnapshotConfiguration.class)
class SubmitApplicationRollbackIT extends AbstractSagaSpringBootIT {

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    @Test
    void submit_ShouldRollbackAllRows_WhenSnapshotEncodingFails() {
        assertThatThrownBy(() -> submitApplicationUseCase.submit(command()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Snapshot test failure");

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Integer.class
        )).isZero();
    }

    private static SubmitApplicationCommand command() {
        return new SubmitApplicationCommand(
                "customer-user-001",
                "CIF000001",
                UUID.fromString("22222222-2222-4222-8222-222222222222"),
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                24,
                "Chi tiêu cá nhân",
                "ACC-000001",
                List.of(new SubmitDocumentCommand(
                        "DMS-OBJ-7c090f3c3fea4b58",
                        LoanDocumentType.INCOME_PROOF
                ))
        );
    }

    @TestConfiguration
    static class FailingSnapshotConfiguration {

        @Bean
        @Primary
        SubmitApplicationSnapshotCodec failingSnapshotCodec() {
            return new SubmitApplicationSnapshotCodec() {

                @Override
                public EncodedSubmitApplicationSnapshot encode(
                        SubmitApplicationAcceptance acceptance) {
                    throw new IllegalStateException("Snapshot test failure");
                }

                @Override
                public SubmitApplicationAcceptance decode(
                        String json,
                        int schemaVersion) {
                    throw new UnsupportedOperationException(
                            "Decode is not used by this test"
                    );
                }
            };
        }
    }
}

