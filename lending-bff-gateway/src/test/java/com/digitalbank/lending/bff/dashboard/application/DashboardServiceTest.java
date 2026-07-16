package com.digitalbank.lending.bff.dashboard.application;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DashboardServiceTest {

    private static final String CORRELATION_ID =
            "b329a632-c0b6-45ff-9cf8-73c1215d926e";
    private static final Instant REQUEST_TIME =
            Instant.parse("2026-06-17T10:20:00Z");

    @Test
    void load_whenCrmAndCoreBalanceAreAvailable_shouldComposeDashboard() {
        DashboardService service = new DashboardService(
                availableProfileReader(),
                availableBalanceReader(25_000_000L)
        );

        DashboardResult result = service.load(requestContext());

        assertAvailableGreeting(result);
        assertAvailableBalance(result, 25_000_000L);
        assertRequestMetadata(result);
    }

    @Test
    void load_whenCrmIsUnavailableAndCoreBalanceIsAvailable_shouldUseFallbackGreeting() {
        CustomerProfileReader profileReader = (customerNo, correlationId) -> {
            throw new CustomerProfileUnavailableException();
        };
        DashboardService service = new DashboardService(
                profileReader,
                availableBalanceReader(25_000_000L)
        );

        DashboardResult result = service.load(requestContext());

        assertThat(result.greeting().text()).isEqualTo("Chào Quý khách");
        assertThat(result.greeting().sourceStatus())
                .isEqualTo(DashboardResult.SourceStatus.FALLBACK);
        assertAvailableBalance(result, 25_000_000L);
        assertRequestMetadata(result);
    }

    @Test
    void load_whenCoreBalanceIsUnavailable_shouldKeepGreetingAndReturnUnavailableAccount() {
        AccountBalanceReader balanceReader = (accountRef, correlationId) -> {
            assertThat(accountRef).isEqualTo("ACC-000001");
            assertThat(correlationId).isEqualTo(CORRELATION_ID);
            throw new AccountBalanceUnavailableException();
        };
        DashboardService service = new DashboardService(
                availableProfileReader(),
                balanceReader
        );

        DashboardResult result = service.load(requestContext());

        assertAvailableGreeting(result);
        assertThat(result.account().accountId()).isEqualTo("ACC-000001");
        assertThat(result.account().balanceStatus())
                .isEqualTo(DashboardResult.BalanceStatus.UNAVAILABLE);
        assertThat(result.account().availableBalance()).isNull();
        assertThat(result.account().currency()).isEqualTo("VND");
        assertRequestMetadata(result);
    }

    @Test
    void load_whenCoreConfirmsZeroBalance_shouldKeepBalanceAvailable() {
        DashboardService service = new DashboardService(
                availableProfileReader(),
                availableBalanceReader(0L)
        );

        DashboardResult result = service.load(requestContext());

        assertAvailableGreeting(result);
        assertAvailableBalance(result, 0L);
    }

    @Test
    void load_whenBalanceReaderFailsUnexpectedly_shouldNotHideFailure() {
        IllegalStateException unexpectedFailure =
                new IllegalStateException("Unexpected balance failure");
        AccountBalanceReader balanceReader = (accountRef, correlationId) -> {
            throw unexpectedFailure;
        };
        DashboardService service = new DashboardService(
                availableProfileReader(),
                balanceReader
        );

        assertThatThrownBy(() -> service.load(requestContext()))
                .isSameAs(unexpectedFailure);
    }

    private static CustomerProfileReader availableProfileReader() {
        return (customerNo, correlationId) -> {
            assertThat(customerNo).isEqualTo("CIF000001");
            assertThat(correlationId).isEqualTo(CORRELATION_ID);
            return new CustomerProfile("Nguyễn Văn A");
        };
    }

    private static AccountBalanceReader availableBalanceReader(long amount) {
        return (accountRef, correlationId) -> {
            assertThat(accountRef).isEqualTo("ACC-000001");
            assertThat(correlationId).isEqualTo(CORRELATION_ID);
            return new AvailableBalance("ACC-000001", amount, "VND");
        };
    }

    private static RequestContext requestContext() {
        return new RequestContext(
                CORRELATION_ID,
                REQUEST_TIME,
                new CustomerIdentity(
                        "customer-user-001",
                        "CIF000001",
                        "ACC-000001",
                        Set.of("lending.dashboard.read")
                )
        );
    }

    private static void assertAvailableGreeting(DashboardResult result) {
        assertThat(result.greeting().text()).isEqualTo("Chào Nguyễn Văn A");
        assertThat(result.greeting().sourceStatus())
                .isEqualTo(DashboardResult.SourceStatus.AVAILABLE);
    }

    private static void assertAvailableBalance(DashboardResult result, long amount) {
        assertThat(result.account().accountId()).isEqualTo("ACC-000001");
        assertThat(result.account().balanceStatus())
                .isEqualTo(DashboardResult.BalanceStatus.AVAILABLE);
        assertThat(result.account().availableBalance()).isEqualTo(amount);
        assertThat(result.account().currency()).isEqualTo("VND");
    }

    private static void assertRequestMetadata(DashboardResult result) {
        assertThat(result.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(result.timestamp()).isEqualTo(REQUEST_TIME);
    }
}
