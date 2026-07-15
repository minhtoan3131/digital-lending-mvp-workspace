package com.digitalbank.lending.simulator.crm;

/**
 * CRM customer-record wire response returned by the Simulator.
 *
 * @param customerNo the CRM customer number
 * @param customerType the customer type
 * @param legalName the customer legal name
 * @param recordStatus the CRM record status
 * @param preferredLanguage the preferred language code
 */
public record CrmCustomerRecordResponse(
        String customerNo,
        String customerType,
        String legalName,
        String recordStatus,
        String preferredLanguage
) {
}
