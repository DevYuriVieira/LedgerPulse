package com.ledgerpulse.application.port;

import com.ledgerpulse.domain.model.LedgerEntry;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LedgerEntryRepositoryPort {

    LedgerEntry save(LedgerEntry entry);

    List<LedgerEntry> findByTenantIdAndEntryDateBetweenOrderByEntryDateAscExternalReferenceAsc(
            String tenantId,
            LocalDate start,
            LocalDate end
    );

    List<LedgerEntry> findByTenantIdOrderByEntryDateDescExternalReferenceAsc(String tenantId);

    Optional<LedgerEntry> findByTenantIdAndExternalReference(String tenantId, String externalReference);

    void deleteAll();
}
