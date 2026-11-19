package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import java.io.IOException;
import java.util.List;

/**
 * Reads one strict root JSON object for a disbursement confirmation.
 *
 * <p>Only {@code approvedAmount} is supported. It must be a whole number that fits in a
 * {@code long}, or null. Bean Validation handles a missing, null or non-positive value. A text,
 * a decimal, a duplicate field and a second root value are rejected. Parser failures are handled
 * by the feature advice without logging their messages or source content.</p>
 */
public final class ConfirmDisbursementRequestDeserializer
        extends StdDeserializer<ConfirmDisbursementRequest> {

    private static final String AMOUNT_FIELD = "approvedAmount";

    public ConfirmDisbursementRequestDeserializer() {
        super(ConfirmDisbursementRequest.class);
    }

    @Override
    public ConfirmDisbursementRequest deserialize(
            JsonParser parser,
            DeserializationContext context) throws IOException {
        if (!parser.isExpectedStartObjectToken()) {
            throw invalid(parser);
        }

        Long approvedAmount = null;
        boolean amountSeen = false;
        JsonToken token;
        while ((token = parser.nextToken()) != JsonToken.END_OBJECT) {
            if (token != JsonToken.FIELD_NAME) {
                throw invalid(parser);
            }
            String field = parser.currentName();
            if (!field.equals(AMOUNT_FIELD)) {
                throw UnrecognizedPropertyException.from(parser, ConfirmDisbursementRequest.class,
                        field, List.<Object>of(AMOUNT_FIELD));
            }
            if (amountSeen) {
                throw invalid(parser);
            }
            amountSeen = true;
            approvedAmount = readAmount(parser);
        }

        // This DTO is the request root. There must not be a second JSON value.
        if (parser.nextToken() != null) {
            throw invalid(parser);
        }
        return new ConfirmDisbursementRequest(approvedAmount);
    }

    private static Long readAmount(JsonParser parser) throws IOException {
        JsonToken valueToken = parser.nextToken();
        if (valueToken == JsonToken.VALUE_NULL) {
            return null;
        }
        boolean fitsInLong = valueToken == JsonToken.VALUE_NUMBER_INT
                && parser.getNumberType() != JsonParser.NumberType.BIG_INTEGER;
        if (!fitsInLong) {
            throw invalid(parser);
        }
        return parser.getLongValue();
    }

    private static JsonMappingException invalid(JsonParser parser) {
        return JsonMappingException.from(parser, "Invalid disbursement confirmation JSON request");
    }
}
