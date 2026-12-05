package com.ledgerpulse.domain.engine;

import com.ledgerpulse.domain.model.ReconciliationDiscrepancy;

import java.util.List;

public record ReconciliationResult(
        String fileSha256,
        int totalRows,
        int matchedCount,
        int discrepancyCount,
        long matchedAmountCents,
        long deltaAmountCents,
        List<ReconciliationDiscrepancy> discrepancies
) {
}
