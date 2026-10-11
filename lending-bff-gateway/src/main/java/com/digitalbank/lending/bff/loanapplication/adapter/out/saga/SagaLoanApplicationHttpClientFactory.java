package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import java.time.Duration;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;

/**
 * Creates single-attempt HTTP clients for the two application operations.
 *
 * <p>Retries, redirects, cookies, and authentication challenge handling are
 * disabled. A bearer token is sent once by the adapter. Connection pool
 * acquisition is bounded as well as connection and response waiting.</p>
 *
 * <p>The owner must close each returned client. These limits are phase and
 * socket inactivity limits, not a deadline for the whole customer request.</p>
 */
final class SagaLoanApplicationHttpClientFactory {

    private SagaLoanApplicationHttpClientFactory() {
    }

    static CloseableHttpClient create(Duration connectTimeout, Duration readTimeout) {
        Timeout connect = Timeout.ofMilliseconds(connectTimeout.toMillis());
        Timeout read = Timeout.ofMilliseconds(readTimeout.toMillis());
        var manager = PoolingHttpClientConnectionManagerBuilder.create()
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(connect)
                        .setSocketTimeout(read)
                        .build())
                .build();

        RequestConfig requests = RequestConfig.custom()
                .setConnectionRequestTimeout(connect)
                .setResponseTimeout(read)
                .setAuthenticationEnabled(false)
                .build();

        return HttpClients.custom()
                .setConnectionManager(manager)
                .setDefaultRequestConfig(requests)
                .disableAutomaticRetries()
                .disableRedirectHandling()
                .disableCookieManagement()
                .build();
    }
}
