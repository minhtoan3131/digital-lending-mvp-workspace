package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import java.io.IOException;

/**
 * Reads contract input only from a JSON string token.
 *
 * <p>Numbers and booleans are not converted to strings, so an OTP with a leading zero keeps its
 * exact text. Null is rejected later by Bean Validation. Rejected values are never put in the
 * error message.</p>
 */
final class InternalContractStringDeserializer extends JsonDeserializer<String> {

    @Override
    public String deserialize(JsonParser parser, DeserializationContext context)
            throws IOException {
        if (!parser.hasToken(JsonToken.VALUE_STRING)) {
            return context.reportInputMismatch(String.class, "Expected a JSON string");
        }
        return parser.getText();
    }
}
