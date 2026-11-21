package com.digitalbank.lending.saga.disbursement.adapter.in.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring scheduling only when {@code digital-lending.saga.disbursement-worker.enabled} is
 * {@code true}.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
        prefix = "digital-lending.saga.disbursement-worker",
        name = "enabled",
        havingValue = "true")
class DisbursementWorkerConfiguration {
}
