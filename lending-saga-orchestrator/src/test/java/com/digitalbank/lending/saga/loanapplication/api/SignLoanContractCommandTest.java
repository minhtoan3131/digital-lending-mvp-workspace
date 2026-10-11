package com.digitalbank.lending.saga.loanapplication.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects application-boundary validation and sensitive-data redaction.
 */
class SignLoanContractCommandTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID CORRELATION_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String CUSTOMER_SUBJECT = "customer-user-001";
    private static final String CIF_CODE = "CIF000001";

    @Test
    void constructor_ShouldAcceptCommand_WhenCanonicalValuesAreValid() {
        assertThatCode(() -> command("1.0", "123456"))
                .doesNotThrowAnyException();
    }

    @Test
    void constructor_ShouldRejectCommand_WhenOtpShapeIsInvalid() {
        assertThatThrownBy(() -> command("1.0", "12345"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("otpCode must contain exactly six digits")
                .hasMessageNotContaining("12345");
    }

    @Test
    void constructor_ShouldRejectCommand_WhenContractVersionIsInvalid() {
        assertThatThrownBy(() -> command("v1.0", "123456"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("contractVersion has an invalid format");
    }

    @Test
    void toString_ShouldRedactOtpAndTrustedCustomerIdentity() {
        String text = command("1.0", "123456").toString();

        assertThat(text)
                .contains("otpCode=REDACTED")
                .contains("customerSubject=REDACTED")
                .contains("cifCode=REDACTED")
                .doesNotContain("123456", CUSTOMER_SUBJECT, CIF_CODE);
    }

    private static SignLoanContractCommand command(String contractVersion, String otpCode) {
        return new SignLoanContractCommand(
                APPLICATION_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE,
                CORRELATION_ID,
                contractVersion,
                otpCode);
    }
}
