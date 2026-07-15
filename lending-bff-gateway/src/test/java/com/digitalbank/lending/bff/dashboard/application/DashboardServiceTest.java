package com.digitalbank.lending.bff.dashboard.application;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DashboardServiceTest {

    private static final String CORRELATION_ID =
            "b329a632-c0b6-45ff-9cf8-73c1215d926e";
    private static final Instant REQUEST_TIME =
            Instant.parse("2026-06-17T10:20:00Z");

    @Test
    void load_whenCrmAndCoreBalanceAreAvailable_shouldComposeDashboard() {
        CustomerProfileReader profileReader = (customerNo, correlationId) -> {
            assertThat(customerNo).isEqualTo("CIF000001");
            assertThat(correlationId).isEqualTo(CORRELATION_ID);
            return new CustomerProfile("Nguyễn Văn A");
        };
        AccountBalanceReader balanceReader = availableBalanceReader();
        DashboardService service = new DashboardService(profileReader, balanceReader);

        DashboardResult result = service.load(requestContext());

        assertThat(result.greeting().text()).isEqualTo("Chào Nguyễn Văn A");
        assertThat(result.greeting().sourceStatus())
                .isEqualTo(DashboardResult.SourceStatus.AVAILABLE);
        assertAvailableBalance(result);
        assertRequestMetadata(result);
    }

    @Test
    void load_whenCrmIsUnavailableAndCoreBalanceIsAvailable_shouldUseFallbackGreeting() {
        CustomerProfileReader profileReader = (customerNo, correlationId) -> {
            assertThat(customerNo).isEqualTo("CIF000001");
            assertThat(correlationId).isEqualTo(CORRELATION_ID);
            throw new CustomerProfileUnavailableException();
        };
        AccountBalanceReader balanceReader = availableBalanceReader();
        DashboardService service = new DashboardService(profileReader, balanceReader);

        DashboardResult result = service.load(requestContext());

        assertThat(result.greeting().text()).isEqualTo("Chào Quý khách");
        assertThat(result.greeting().sourceStatus())
                .isEqualTo(DashboardResult.SourceStatus.FALLBACK);
        assertAvailableBalance(result);
        assertRequestMetadata(result);
    }

    private static AccountBalanceReader availableBalanceReader() {
        return (accountRef, correlationId) -> {
            assertThat(accountRef).isEqualTo("ACC-000001");
            assertThat(correlationId).isEqualTo(CORRELATION_ID);
            return new AvailableBalance("ACC-000001", 25_000_000L, "VND");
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

    private static void assertAvailableBalance(DashboardResult result) {
        assertThat(result.account().accountId()).isEqualTo("ACC-000001");
        assertThat(result.account().balanceStatus())
                .isEqualTo(DashboardResult.BalanceStatus.AVAILABLE);
        assertThat(result.account().availableBalance()).isEqualTo(25_000_000L);
        assertThat(result.account().currency()).isEqualTo("VND");
    }

    private static void assertRequestMetadata(DashboardResult result) {
        assertThat(result.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(result.timestamp()).isEqualTo(REQUEST_TIME);
    }
}
