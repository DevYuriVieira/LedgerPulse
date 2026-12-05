package com.ledgerpulse.domain.model;

import com.ledgerpulse.domain.enums.BatchStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "reconciliation_batches")
public class ReconciliationBatch {

    private static final int MAX_ERROR_LENGTH = 990;

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "file_sha256", length = 64)
    private String fileSha256;

    @Column(name = "input_s3_key", nullable = false, length = 512)
    private String inputS3Key;

    @Column(name = "report_pdf_s3_key", length = 512)
    private String reportPdfS3Key;

    @Column(name = "report_pdf_sha256", length = 64)
    private String reportPdfSha256;

    @Column(name = "report_csv_s3_key", length = 512)
    private String reportCsvS3Key;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private BatchStatus status;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "matched_count", nullable = false)
    private int matchedCount;

    @Column(name = "discrepancy_count", nullable = false)
    private int discrepancyCount;

    @Column(name = "matched_amount_cents", nullable = false)
    private long matchedAmountCents;

    @Column(name = "delta_amount_cents", nullable = false)
    private long deltaAmountCents;

    @Column(name = "processing_ms")
    private Long processingMs;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ReconciliationBatch() {
    }

    public ReconciliationBatch(
            UUID id,
            String tenantId,
            LocalDate periodStart,
            LocalDate periodEnd,
            String fileName,
            String inputS3Key,
            String traceId
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
        this.fileName = fileName;
        this.inputS3Key = inputS3Key;
        this.traceId = traceId;
        this.status = BatchStatus.AWAITING_UPLOAD;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public boolean isFinalized() {
        return status == BatchStatus.COMPLETED || status == BatchStatus.DEDUPLICATED;
    }

    public void markProcessing(String traceId) {
        this.status = BatchStatus.PROCESSING;
        if (traceId != null && !traceId.isBlank()) {
            this.traceId = traceId;
        }
        this.errorMessage = null;
    }

    public void markCompleted(
            String fileSha256,
            int totalRows,
            int matchedCount,
            int discrepancyCount,
            long matchedAmountCents,
            long deltaAmountCents,
            String reportPdfS3Key,
            String reportPdfSha256,
            String reportCsvS3Key,
            long processingMs,
            Instant completedAt
    ) {
        this.fileSha256 = fileSha256;
        this.totalRows = totalRows;
        this.matchedCount = matchedCount;
        this.discrepancyCount = discrepancyCount;
        this.matchedAmountCents = matchedAmountCents;
        this.deltaAmountCents = deltaAmountCents;
        this.reportPdfS3Key = reportPdfS3Key;
        this.reportPdfSha256 = reportPdfSha256;
        this.reportCsvS3Key = reportCsvS3Key;
        this.processingMs = processingMs;
        this.status = BatchStatus.COMPLETED;
        this.errorMessage = null;
        this.completedAt = completedAt;
    }

    public void markDeduplicated(
            UUID originalBatchId,
            String reportPdfS3Key,
            String reportPdfSha256,
            String reportCsvS3Key,
            long processingMs,
            Instant completedAt
    ) {
        this.status = BatchStatus.DEDUPLICATED;
        this.reportPdfS3Key = reportPdfS3Key;
        this.reportPdfSha256 = reportPdfSha256;
        this.reportCsvS3Key = reportCsvS3Key;
        this.processingMs = processingMs;
        this.errorMessage = "Duplicate statement checksum already reconciled by batch " + originalBatchId;
        this.completedAt = completedAt;
    }

    public void markFailed(String errorMessage) {
        this.status = BatchStatus.FAILED;
        if (errorMessage != null && errorMessage.length() > MAX_ERROR_LENGTH) {
            this.errorMessage = errorMessage.substring(0, MAX_ERROR_LENGTH);
        } else {
            this.errorMessage = errorMessage;
        }
    }

    public UUID getId() {
        return id;
    }

    public String getTenantId() {
        return tenantId;
    }

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public LocalDate getPeriodEnd() {
        return periodEnd;
    }

    public String getFileName() {
        return fileName;
    }

    public String getFileSha256() {
        return fileSha256;
    }

    public String getInputS3Key() {
        return inputS3Key;
    }

    public String getReportPdfS3Key() {
        return reportPdfS3Key;
    }

    public String getReportPdfSha256() {
        return reportPdfSha256;
    }

    public String getReportCsvS3Key() {
        return reportCsvS3Key;
    }

    public BatchStatus getStatus() {
        return status;
    }

    public int getTotalRows() {
        return totalRows;
    }

    public int getMatchedCount() {
        return matchedCount;
    }

    public int getDiscrepancyCount() {
        return discrepancyCount;
    }

    public long getMatchedAmountCents() {
        return matchedAmountCents;
    }

    public long getDeltaAmountCents() {
        return deltaAmountCents;
    }

    public Long getProcessingMs() {
        return processingMs;
    }

    public String getTraceId() {
        return traceId;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
