package com.digitalbank.lending.saga.underwriting.adapter.in.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Configuration class responsible for enabling Spring's task scheduling capabilities.
 *
 * <p>Scheduling is conditionally activated only when the underwriting worker
 * property {@code digital-lending.saga.underwriting-worker.enabled} is set to {@code true}.
 * This prevents background polling workers from running during testing or in environments
 * where background task execution is not desired.</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
        prefix = "digital-lending.saga.underwriting-worker",
        name = "enabled",
        havingValue = "true")
class UnderwritingWorkerConfiguration {
}

