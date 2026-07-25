package com.digitalbank.lending.bff.document.adapter.out.fallback;

import com.digitalbank.lending.bff.document.application.DocumentStoragePort;
import com.digitalbank.lending.bff.document.application.DocumentStorageUnavailableException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Keeps the BFF fail-safe until the real DMS adapter is added in W4.
 *
 * <p>This fallback never reports a successful upload.</p>
 */
@Configuration(proxyBeanMethods = false)
public class DocumentStorageFallbackConfiguration {

    @Bean
    @ConditionalOnMissingBean(DocumentStoragePort.class)
    DocumentStoragePort unavailableDocumentStoragePort() {
        return command -> {
            throw new DocumentStorageUnavailableException();
        };
    }
}
