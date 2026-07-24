package com.digitalbank.lending.simulator.dms;

import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
final class UuidDmsDocumentReferenceGenerator
        implements DmsDocumentReferenceGenerator {

    @Override
    public String nextReference() {
        return "DMS-OBJ-" + UUID.randomUUID().toString().replace("-", "");
    }
}
