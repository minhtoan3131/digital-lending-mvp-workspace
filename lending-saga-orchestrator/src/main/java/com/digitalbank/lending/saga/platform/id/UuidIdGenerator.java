package com.digitalbank.lending.saga.platform.id;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
final class UuidIdGenerator implements IdGenerator {

    @Override
    public UUID newId() {
        return UUID.randomUUID();
    }
}
