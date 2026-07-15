package com.digitalbank.lending.simulator.crm;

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
class CrmCustomerRecordControllerTest {

    private static final UUID CORRELATION_ID =
            UUID.fromString("b329a632-c0b6-45ff-9cf8-73c1215d926e");

    @Mock
    private SimulatorCallJournalWriter journalWriter;

    @Mock
    private SimulatorFaultProfileService faultProfileService;

    @Test
    void getCustomerRecord_whenCrmIsAvailable_shouldReturnActiveRecordAndJournalCall() {
        given(faultProfileService.show()).willReturn(profileState(SimulatorFaultProfile.NONE));
        CrmCustomerRecordController controller = controller();

        var response = controller.getCustomerRecord("CIF000001", CORRELATION_ID);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().legalName()).isEqualTo("Nguyễn Văn A");
        assertThat(response.getBody().recordStatus()).isEqualTo("A");

        SimulatorCallJournalWriteCommand command = capturedJournalCommand();
        assertThat(command.callName()).isEqualTo("CRM_GET");
        assertThat(command.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(command.resultStatus()).isEqualTo("SUCCESS");
    }

    @Test
    void getCustomerRecord_whenCrmUnavailableProfileIsActive_shouldReturn503AndJournalCall() {
        given(faultProfileService.show())
                .willReturn(profileState(SimulatorFaultProfile.CRM_UNAVAILABLE));
        CrmCustomerRecordController controller = controller();

        var response = controller.getCustomerRecord("CIF000001", CORRELATION_ID);

        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getBody()).isNull();

        SimulatorCallJournalWriteCommand command = capturedJournalCommand();
        assertThat(command.callName()).isEqualTo("CRM_GET");
        assertThat(command.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(command.resultStatus()).isEqualTo("UNAVAILABLE");
        assertThat(command.detail()).isEqualTo("crm unavailable fault profile active");
    }

    private CrmCustomerRecordController controller() {
        return new CrmCustomerRecordController(journalWriter, faultProfileService);
    }

    private SimulatorCallJournalWriteCommand capturedJournalCommand() {
        ArgumentCaptor<SimulatorCallJournalWriteCommand> command =
                ArgumentCaptor.forClass(SimulatorCallJournalWriteCommand.class);
        then(journalWriter).should().record(command.capture());
        return command.getValue();
    }

    private static SimulatorFaultProfileState profileState(SimulatorFaultProfile profile) {
        return new SimulatorFaultProfileState(
                profile,
                profile.description(),
                Instant.parse("2026-06-17T10:20:00Z")
        );
    }
}
