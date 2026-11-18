package com.digitalbank.lending.saga.platform.security.diagnostict;

import java.util.List;

public record ServiceContextResponse(
        String authorizedParty,
        List<String> scopes
) {
}