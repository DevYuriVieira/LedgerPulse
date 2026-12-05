package com.ledgerpulse.application.port;

import com.ledgerpulse.domain.model.ReconciliationDiscrepancy;

import java.util.List;
import java.util.UUID;

public interface DiscrepancyRepositoryPort {

    <S extends ReconciliationDiscrepancy> List<S> saveAll(Iterable<S> entities);

    List<ReconciliationDiscrepancy> findByBatchIdOrderByDiscrepancyTypeAscExternalReferenceAsc(UUID batchId);

    void deleteByBatchId(UUID batchId);
}
