package com.ledgerpulse.application;

import com.ledgerpulse.application.port.LedgerEntryRepositoryPort;
import com.ledgerpulse.domain.model.LedgerEntry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class LedgerEntryService {

    private final LedgerEntryRepositoryPort repository;

    public LedgerEntryService(LedgerEntryRepositoryPort repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<LedgerEntry> listByTenant(String tenantId) {
        return repository.findByTenantIdOrderByEntryDateDescExternalReferenceAsc(tenantId);
    }

    @Transactional
    public LedgerEntry recordEntry(
            String tenantId,
            String externalReference,
            long amountCents,
            String currency,
            LocalDate entryDate,
            String channel,
            String counterparty
    ) {
        LedgerEntry entry = new LedgerEntry(
                UUID.randomUUID(),
                tenantId,
                externalReference,
                amountCents,
                currency.toUpperCase(Locale.ROOT),
                entryDate,
                channel.toUpperCase(Locale.ROOT),
                counterparty
        );
        return repository.save(entry);
    }

    @Transactional
    public void ensureExists(
            String tenantId,
            String externalReference,
            long amountCents,
            String currency,
            LocalDate entryDate,
            String channel,
            String counterparty
    ) {
        if (repository.findByTenantIdAndExternalReference(tenantId, externalReference).isEmpty()) {
            recordEntry(tenantId, externalReference, amountCents, currency, entryDate, channel, counterparty);
        }
    }
}
