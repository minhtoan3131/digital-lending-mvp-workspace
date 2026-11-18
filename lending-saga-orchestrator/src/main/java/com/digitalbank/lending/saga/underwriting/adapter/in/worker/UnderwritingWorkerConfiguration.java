package com.digitalbank.lending.saga.underwriting.adapter.in.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring scheduling only when {@code digital-lending.saga.underwriting-worker.enabled} is
 * {@code true}. This keeps background polling off in tests and other environments.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
        prefix = "digital-lending.saga.underwriting-worker",
        name = "enabled",
        havingValue = "true")
class UnderwritingWorkerConfiguration {
}

