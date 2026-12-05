package com.ledgerpulse.interfaces.rest.dto;

import com.ledgerpulse.domain.enums.BatchStatus;
import com.ledgerpulse.domain.model.ReconciliationBatch;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record BatchResponse(
        UUID id,
        String tenantId,
        LocalDate periodStart,
        LocalDate periodEnd,
        String fileName,
        String fileSha256,
        String inputS3Key,
        String reportPdfS3Key,
        String reportPdfSha256,
        String reportCsvS3Key,
        BatchStatus status,
        int totalRows,
        int matchedCount,
        int discrepancyCount,
        long matchedAmountCents,
        long deltaAmountCents,
        Long processingMs,
        String traceId,
        String errorMessage,
        Instant createdAt,
        Instant completedAt
) {
    public static BatchResponse from(ReconciliationBatch batch) {
        return new BatchResponse(
                batch.getId(),
                batch.getTenantId(),
                batch.getPeriodStart(),
                batch.getPeriodEnd(),
                batch.getFileName(),
                batch.getFileSha256(),
                batch.getInputS3Key(),
                batch.getReportPdfS3Key(),
                batch.getReportPdfSha256(),
                batch.getReportCsvS3Key(),
                batch.getStatus(),
                batch.getTotalRows(),
                batch.getMatchedCount(),
                batch.getDiscrepancyCount(),
                batch.getMatchedAmountCents(),
                batch.getDeltaAmountCents(),
                batch.getProcessingMs(),
                batch.getTraceId(),
                batch.getErrorMessage(),
                batch.getCreatedAt(),
                batch.getCompletedAt()
        );
    }
}
