package com.ledgerpulse.infrastructure.persistence;

import com.ledgerpulse.application.port.LedgerEntryRepositoryPort;
import com.ledgerpulse.domain.model.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SpringDataLedgerEntryRepository extends JpaRepository<LedgerEntry, UUID>, LedgerEntryRepositoryPort {
}
