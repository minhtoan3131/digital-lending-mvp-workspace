package com.digitalbank.lending.saga.platform.security.diagnostict;

import java.util.List;

public record OperatorContextResponse(
        String subject,
        List<String> roles,
        List<String> scopes
) {
}