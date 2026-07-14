package com.digitalbank.lending.simulator.crm;

public record CrmCustomerRecordResponse(
        String customerNo,
        String customerType,
        String legalName,
        String recordStatus,
        String preferredLanguage
) {
}
