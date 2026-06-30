package com.digitalbank.lending.saga.platform.security.diagnostict;

import java.util.List;

/**
 * Response for the operator context endpoint.
 *
 * @param subject the operator subject from the token
 * @param roles the operator roles
 * @param scopes the operator scopes
 */
public record OperatorContextResponse(
        String subject,
        List<String> roles,
        List<String> scopes
) {
}