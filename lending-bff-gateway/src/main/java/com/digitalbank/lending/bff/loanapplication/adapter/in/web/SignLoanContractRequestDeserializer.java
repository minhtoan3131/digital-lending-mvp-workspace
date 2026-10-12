package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reads one strict root JSON object for a public signing request.
 *
 * <p>Only contractVersion and otpCode are supported. Values must be JSON
 * strings or null; Bean Validation handles missing, null, and invalid text.
 * Duplicate fields and trailing root values are rejected. This reader is
 * specific to this request type and must not be reused for nested objects.</p>
 *
 * <p>Parser failures are handled by the feature advice without logging their
 * messages or source content. No value is trimmed or converted to a number.</p>
 */
public final class SignLoanContractRequestDeserializer
        extends StdDeserializer<SignLoanContractRequest> {

    public SignLoanContractRequestDeserializer() {
        super(SignLoanContractRequest.class);
    }

    /**
     * Reads both public fields without scalar coercion or last-value-wins rules.
     * Unsupported field names are classified separately from malformed input.
     */
    @Override
    public SignLoanContractRequest deserialize(
            JsonParser parser,
            DeserializationContext context) throws IOException {
        if (!parser.isExpectedStartObjectToken()) {
            throw invalid(parser);
        }

        Set<String> seenFields = new HashSet<>();
        String contractVersion = null;
        String otpCode = null;
        JsonToken token;
        while ((token = parser.nextToken()) != JsonToken.END_OBJECT) {
            if (token != JsonToken.FIELD_NAME) {
                throw invalid(parser);
            }
            String field = parser.currentName();
            if (!field.equals("contractVersion") && !field.equals("otpCode")) {
                throw UnrecognizedPropertyException.from(parser, SignLoanContractRequest.class,
                        field, List.<Object>of("contractVersion", "otpCode"));
            }
            if (!seenFields.add(field)) {
                throw invalid(parser);
            }

            JsonToken valueToken = parser.nextToken();
            String value;
            if (valueToken == JsonToken.VALUE_STRING) {
                value = parser.getText();
            } else if (valueToken == JsonToken.VALUE_NULL) {
                value = null;
            } else {
                throw invalid(parser);
            }
            if (field.equals("contractVersion")) {
                contractVersion = value;
            } else {
                otpCode = value;
            }
        }

        // This DTO is the request root. There must not be a second JSON value.
        if (parser.nextToken() != null) {
            throw invalid(parser);
        }
        return new SignLoanContractRequest(contractVersion, otpCode);
    }

    private static JsonMappingException invalid(JsonParser parser) {
        return JsonMappingException.from(parser, "Invalid contract signing JSON request");
    }
}
