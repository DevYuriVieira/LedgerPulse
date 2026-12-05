package com.ledgerpulse.domain.engine;

import java.time.LocalDate;

public record StatementRow(
        int lineNumber,
        String externalReference,
        long amountCents,
        String currency,
        LocalDate entryDate
) {
}
