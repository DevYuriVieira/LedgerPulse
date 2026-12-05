package com.ledgerpulse.application.port;

import com.ledgerpulse.domain.model.ReconciliationBatch;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BatchRepositoryPort {

    ReconciliationBatch save(ReconciliationBatch batch);

    ReconciliationBatch saveAndFlush(ReconciliationBatch batch);

    Optional<ReconciliationBatch> findById(UUID id);

    Optional<ReconciliationBatch> findByInputS3Key(String inputS3Key);

    Optional<ReconciliationBatch> findByTenantIdAndFileSha256(String tenantId, String fileSha256);

    List<ReconciliationBatch> findByFilter(BatchFilter filter);

    void deleteAll();
}
