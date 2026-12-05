package com.ledgerpulse.interfaces.rest.dto;

import com.ledgerpulse.domain.enums.DiscrepancyType;
import com.ledgerpulse.domain.model.ReconciliationDiscrepancy;

import java.time.LocalDate;
import java.util.UUID;

public record DiscrepancyResponse(
        UUID id,
        UUID batchId,
        String externalReference,
        DiscrepancyType discrepancyType,
        Long ledgerAmountCents,
        Long statementAmountCents,
        long deltaCents,
        String currency,
        LocalDate entryDate,
        String details
) {
    public static DiscrepancyResponse from(ReconciliationDiscrepancy d) {
        return new DiscrepancyResponse(
                d.getId(),
                d.getBatchId(),
                d.getExternalReference(),
                d.getDiscrepancyType(),
                d.getLedgerAmountCents(),
                d.getStatementAmountCents(),
                d.getDeltaCents(),
                d.getCurrency(),
                d.getEntryDate(),
                d.getDetails()
        );
    }
}
