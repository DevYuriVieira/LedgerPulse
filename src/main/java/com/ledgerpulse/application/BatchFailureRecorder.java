package com.ledgerpulse.application;

import com.ledgerpulse.application.port.BatchRepositoryPort;
import com.ledgerpulse.application.port.MetricsPort;
import com.ledgerpulse.domain.model.ReconciliationBatch;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

@Service
public class BatchFailureRecorder {

    private final BatchRepositoryPort batchRepository;
    private final MetricsPort metrics;
    private final Clock clock;

    public BatchFailureRecorder(BatchRepositoryPort batchRepository, MetricsPort metrics, Clock clock) {
        this.batchRepository = batchRepository;
        this.metrics = metrics;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(UUID batchId, String errorMessage) {
        batchRepository.findById(batchId).ifPresent(batch -> {
            if (!batch.isFinalized()) {
                batch.markFailed(errorMessage);
                batchRepository.saveAndFlush(batch);
                metrics.incrementFailed();
            }
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<ReconciliationBatch> tryRecoverConcurrentDeduplication(
            UUID duplicateBatchId,
            String tenantId,
            String checksum,
            long elapsedMs
    ) {
        Optional<ReconciliationBatch> winnerOpt = batchRepository
                .findByTenantIdAndFileSha256(tenantId, checksum)
                .filter(other -> !other.getId().equals(duplicateBatchId));
        if (winnerOpt.isEmpty()) {
            return Optional.empty();
        }
        ReconciliationBatch winner = winnerOpt.get();
        return batchRepository.findById(duplicateBatchId).map(duplicate -> {
            duplicate.markDeduplicated(
                    winner.getId(),
                    winner.getReportPdfS3Key(),
                    winner.getReportPdfSha256(),
                    winner.getReportCsvS3Key(),
                    elapsedMs,
                    clock.instant()
            );
            ReconciliationBatch saved = batchRepository.saveAndFlush(duplicate);
            metrics.incrementDeduped();
            return saved;
        });
    }
}
