package com.digitalbank.lending.bff.dashboard.application;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DashboardServiceTest {

    @Test
    void load_whenCrmAndCoreBalanceAreAvailable_shouldComposeDashboard() {
        CustomerProfileReader profileReader = (customerNo, correlationId) -> {
            assertThat(customerNo).isEqualTo("CIF000001");
            assertThat(correlationId).isEqualTo("b329a632-c0b6-45ff-9cf8-73c1215d926e");
            return new CustomerProfile("Nguyễn Văn A");
        };
        AccountBalanceReader balanceReader = (accountRef, correlationId) -> {
            assertThat(accountRef).isEqualTo("ACC-000001");
            assertThat(correlationId).isEqualTo("b329a632-c0b6-45ff-9cf8-73c1215d926e");
            return new AvailableBalance("ACC-000001", 25_000_000L, "VND");
        };
        DashboardService service = new DashboardService(profileReader, balanceReader);
        Instant requestTime = Instant.parse("2026-06-17T10:20:00Z");
        RequestContext context = new RequestContext(
                "b329a632-c0b6-45ff-9cf8-73c1215d926e",
                requestTime,
                new CustomerIdentity(
                        "customer-user-001",
                        "CIF000001",
                        "ACC-000001",
                        Set.of("lending.dashboard.read")
                )
        );

        DashboardResult result = service.load(context);

        assertThat(result.greeting().text()).isEqualTo("Chào Nguyễn Văn A");
        assertThat(result.greeting().sourceStatus()).isEqualTo(DashboardResult.SourceStatus.AVAILABLE);
        assertThat(result.account().accountId()).isEqualTo("ACC-000001");
        assertThat(result.account().balanceStatus()).isEqualTo(DashboardResult.BalanceStatus.AVAILABLE);
        assertThat(result.account().availableBalance()).isEqualTo(25_000_000L);
        assertThat(result.account().currency()).isEqualTo("VND");
        assertThat(result.correlationId()).isEqualTo("b329a632-c0b6-45ff-9cf8-73c1215d926e");
        assertThat(result.timestamp()).isEqualTo(requestTime);
    }
}
