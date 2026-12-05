package com.ledgerpulse.application.port;

import com.ledgerpulse.domain.enums.BatchStatus;

import java.time.LocalDate;

public record BatchFilter(
        String tenantId,
        BatchStatus status,
        LocalDate periodStart,
        LocalDate periodEnd
) {
}
