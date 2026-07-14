package com.digitalbank.lending.bff.platform.security.jwt;

import java.util.regex.Pattern;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Checks required claims in a Customer JWT.
 *
 * <p>This validator checks that the JWT has a subject.
 * The subject is the customer user id in the token.
 *
 * <p>This validator also checks the {@code cifCode} claim.
 * The CIF code must exist and must use the correct format.
 *
 * <p>If one required claim is missing or invalid, the JWT is rejected
 * as an invalid token.
 */

public final class CustomerRequiredClaimsJwtValidator implements OAuth2TokenValidator<Jwt> {

    private static final Pattern CIF_CODE_PATTERN = Pattern.compile("^[A-Z0-9]{6,32}$");
    private static final Pattern ACCOUNT_REF_PATTERN = Pattern.compile("^[A-Z0-9-]{6,64}$");

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            return failure("JWT subject is required");
        }

        String cifCode = jwt.getClaimAsString("cifCode");
        if (cifCode == null || cifCode.isBlank()) {
            return failure("JWT cifCode claim is required");
        }

        if (!CIF_CODE_PATTERN.matcher(cifCode).matches()) {
            return failure("JWT cifCode claim has invalid format");
        }

        String primaryAccountRef = jwt.getClaimAsString("primaryAccountRef");
        if (primaryAccountRef == null || primaryAccountRef.isBlank()) {
            return failure("JWT primaryAccountRef claim is required");
        }

        if (!ACCOUNT_REF_PATTERN.matcher(primaryAccountRef).matches()) {
            return failure("JWT primaryAccountRef claim has invalid format");
        }

        return OAuth2TokenValidatorResult.success();
    }

    private static OAuth2TokenValidatorResult failure(String description) {
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", description, null)
        );
    }
}
