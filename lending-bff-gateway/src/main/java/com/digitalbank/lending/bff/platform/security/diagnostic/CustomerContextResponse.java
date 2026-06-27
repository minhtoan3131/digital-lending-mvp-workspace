package com.digitalbank.lending.bff.platform.security.diagnostic;

import java.time.Instant;
import java.util.List;

public record CustomerContextResponse(
        String subject,
        String cifCodeMasked,
        List<String> scopes,
        String correlationId,
        Instant requestTime
) {
}
