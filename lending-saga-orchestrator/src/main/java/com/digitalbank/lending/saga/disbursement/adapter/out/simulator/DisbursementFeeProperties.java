package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The fee for one disbursement, as read from the configuration. The amount is a whole number of
 * VND. {@code DisbursementFee} checks both values.
 */
@ConfigurationProperties(prefix = "digital-lending.saga.disbursement-fee")
public record DisbursementFeeProperties(long amount, String currency) {
}
