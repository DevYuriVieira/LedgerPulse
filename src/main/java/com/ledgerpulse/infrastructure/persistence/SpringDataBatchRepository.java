package com.ledgerpulse.infrastructure.persistence;

import com.ledgerpulse.application.port.BatchFilter;
import com.ledgerpulse.application.port.BatchRepositoryPort;
import com.ledgerpulse.domain.model.ReconciliationBatch;
import com.ledgerpulse.infrastructure.persistence.specification.ReconciliationBatchSpecification;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.UUID;

public interface SpringDataBatchRepository
        extends JpaRepository<ReconciliationBatch, UUID>, JpaSpecificationExecutor<ReconciliationBatch>, BatchRepositoryPort {

    @Override
    default List<ReconciliationBatch> findByFilter(BatchFilter filter) {
        return findAll(
                ReconciliationBatchSpecification.from(filter),
                Sort.by(Sort.Direction.DESC, "createdAt")
        );
    }
}
