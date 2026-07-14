package com.digitalbank.lending.simulator.core;

import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.then;

@ExtendWith(MockitoExtension.class)
class CoreBalanceControllerTest {

    @Mock
    private SimulatorCallJournalWriter journalWriter;

    @Test
    void getBalance_whenFixtureExists_shouldReturnActiveBalanceAndJournalCall() {
        CoreBalanceController controller = new CoreBalanceController(journalWriter);
        UUID correlationId = UUID.fromString("b329a632-c0b6-45ff-9cf8-73c1215d926e");

        var response = controller.getBalance("ACC-000001", correlationId);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().accountState()).isEqualTo("A");
        assertThat(response.getBody().availableFunds()).isEqualTo(25_000_000L);
        assertThat(response.getBody().currencyNumeric()).isEqualTo("704");

        ArgumentCaptor<SimulatorCallJournalWriteCommand> command =
                ArgumentCaptor.forClass(SimulatorCallJournalWriteCommand.class);
        then(journalWriter).should().record(command.capture());
        assertThat(command.getValue().callName()).isEqualTo("CORE_BALANCE_GET");
        assertThat(command.getValue().correlationId()).isEqualTo(correlationId);
        assertThat(command.getValue().resultStatus()).isEqualTo("SUCCESS");
    }
}
