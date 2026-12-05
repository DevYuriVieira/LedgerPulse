package com.ledgerpulse.interfaces.rest.dto;

import com.ledgerpulse.domain.model.LedgerEntry;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LedgerEntryResponse(
        UUID id,
        String tenantId,
        String externalReference,
        long amountCents,
        String currency,
        LocalDate entryDate,
        String channel,
        String counterparty,
        Instant createdAt
) {
    public static LedgerEntryResponse from(LedgerEntry entry) {
        return new LedgerEntryResponse(
                entry.getId(),
                entry.getTenantId(),
                entry.getExternalReference(),
                entry.getAmountCents(),
                entry.getCurrency(),
                entry.getEntryDate(),
                entry.getChannel(),
                entry.getCounterparty(),
                entry.getCreatedAt()
        );
    }
}
