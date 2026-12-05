package com.ledgerpulse.infrastructure.persistence;

import com.ledgerpulse.application.port.DiscrepancyRepositoryPort;
import com.ledgerpulse.domain.model.ReconciliationDiscrepancy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SpringDataDiscrepancyRepository extends JpaRepository<ReconciliationDiscrepancy, UUID>, DiscrepancyRepositoryPort {
}
