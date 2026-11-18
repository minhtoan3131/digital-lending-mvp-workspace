package com.digitalbank.lending.simulator.crm;

/**
 * CRM customer-record wire response.
 */
public record CrmCustomerRecordResponse(
        String customerNo,
        String customerType,
        String legalName,
        String recordStatus,
        String preferredLanguage
) {
}
