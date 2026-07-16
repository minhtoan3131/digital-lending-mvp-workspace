package com.digitalbank.lending.simulator.core;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileState;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

@ExtendWith(MockitoExtension.class)
class CoreBalanceControllerTest {

    private static final UUID CORRELATION_ID =
            UUID.fromString("b329a632-c0b6-45ff-9cf8-73c1215d926e");

    @Mock
    private SimulatorCallJournalWriter journalWriter;

    @Mock
    private SimulatorFaultProfileService faultProfileService;

    @Test
    void getBalance_whenCoreIsAvailable_shouldReturnActiveBalanceAndJournalCall() {
        given(faultProfileService.show())
                .willReturn(profileState(SimulatorFaultProfile.NONE));
        CoreBalanceController controller = controller();

        var response = controller.getBalance("ACC-000001", CORRELATION_ID);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().accountState()).isEqualTo("A");
        assertThat(response.getBody().availableFunds()).isEqualTo(25_000_000L);
        assertThat(response.getBody().currencyNumeric()).isEqualTo("704");

        SimulatorCallJournalWriteCommand command = capturedJournalCommand();
        assertThat(command.callName()).isEqualTo("CORE_BALANCE_GET");
        assertThat(command.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(command.resultStatus()).isEqualTo("SUCCESS");
        assertThat(command.detail()).isEqualTo("active account balance returned");
    }

    @Test
    void getBalance_whenCoreUnavailableProfileIsActive_shouldReturn503AndJournalCall() {
        given(faultProfileService.show()).willReturn(
                profileState(SimulatorFaultProfile.CORE_BALANCE_UNAVAILABLE)
        );
        CoreBalanceController controller = controller();

        var response = controller.getBalance("ACC-000001", CORRELATION_ID);

        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getBody()).isNull();

        SimulatorCallJournalWriteCommand command = capturedJournalCommand();
        assertThat(command.callName()).isEqualTo("CORE_BALANCE_GET");
        assertThat(command.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(command.resultStatus()).isEqualTo("UNAVAILABLE");
        assertThat(command.detail())
                .isEqualTo("core balance unavailable fault profile active");
    }

    @Test
    void getBalance_whenFixtureDoesNotExist_shouldReturn404AndJournalCall() {
        given(faultProfileService.show())
                .willReturn(profileState(SimulatorFaultProfile.NONE));
        CoreBalanceController controller = controller();

        var response = controller.getBalance("ACC-UNKNOWN", CORRELATION_ID);

        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat(response.getBody()).isNull();

        SimulatorCallJournalWriteCommand command = capturedJournalCommand();
        assertThat(command.callName()).isEqualTo("CORE_BALANCE_GET");
        assertThat(command.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(command.resultStatus()).isEqualTo("NOT_FOUND");
        assertThat(command.detail()).isEqualTo("account balance not found");
    }

    private CoreBalanceController controller() {
        return new CoreBalanceController(journalWriter, faultProfileService);
    }

    private SimulatorCallJournalWriteCommand capturedJournalCommand() {
        ArgumentCaptor<SimulatorCallJournalWriteCommand> command =
                ArgumentCaptor.forClass(SimulatorCallJournalWriteCommand.class);
        then(journalWriter).should().record(command.capture());
        return command.getValue();
    }

    private static SimulatorFaultProfileState profileState(
            SimulatorFaultProfile profile
    ) {
        return new SimulatorFaultProfileState(
                profile,
                profile.description(),
                Instant.parse("2026-06-17T10:20:00Z")
        );
    }
}
