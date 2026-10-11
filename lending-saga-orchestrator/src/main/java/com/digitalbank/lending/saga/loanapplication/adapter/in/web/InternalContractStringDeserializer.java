package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import java.io.IOException;

/**
 * Reads contract input only from a JSON string token.
 *
 * <p>Numbers and booleans must not be converted to strings. In particular,
 * an OTP with a leading zero must keep its exact text. Null values are
 * rejected later by Bean Validation. Rejected values are never included
 * in this reader's error message.</p>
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
