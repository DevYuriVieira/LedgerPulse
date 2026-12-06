package com.ledgerpulse.application;

import com.ledgerpulse.application.port.BatchFilter;
import com.ledgerpulse.application.port.BatchRepositoryPort;
import com.ledgerpulse.application.port.DiscrepancyRepositoryPort;
import com.ledgerpulse.application.port.LedgerEntryRepositoryPort;
import com.ledgerpulse.application.port.MetricsPort;
import com.ledgerpulse.application.port.ReportGeneratorPort;
import com.ledgerpulse.application.port.StoragePort;
import com.ledgerpulse.application.port.StorageSettings;
import com.ledgerpulse.domain.engine.ReconciliationEngine;
import com.ledgerpulse.domain.engine.ReconciliationResult;
import com.ledgerpulse.domain.exception.InvalidBatchStateException;
import com.ledgerpulse.domain.exception.ResourceNotFoundException;
import com.ledgerpulse.domain.model.LedgerEntry;
import com.ledgerpulse.domain.model.ReconciliationBatch;
import com.ledgerpulse.domain.model.ReconciliationDiscrepancy;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);
    private static final Pattern TENANT_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    public record PresignResult(
            UUID batchId,
            String tenantId,
            String inputBucket,
            String inputS3Key,
            String uploadUrl,
            int expiresInMinutes
    ) {
    }

    public record ReportLinks(
            UUID batchId,
            String pdfUrl,
            String reportPdfSha256,
            String csvUrl,
            int expiresInMinutes
    ) {
    }

    private final BatchRepositoryPort batchRepository;
    private final LedgerEntryRepositoryPort ledgerEntryRepository;
    private final DiscrepancyRepositoryPort discrepancyRepository;
    private final ReconciliationEngine engine;
    private final ReportGeneratorPort reportGenerator;
    private final StoragePort storagePort;
    private final StorageSettings storageSettings;
    private final MetricsPort metrics;
    private final BatchFailureRecorder failureRecorder;
    private final Clock clock;
    private final Optional<Tracer> tracer;

    public ReconciliationService(
            BatchRepositoryPort batchRepository,
            LedgerEntryRepositoryPort ledgerEntryRepository,
            DiscrepancyRepositoryPort discrepancyRepository,
            ReconciliationEngine engine,
            ReportGeneratorPort reportGenerator,
            StoragePort storagePort,
            StorageSettings storageSettings,
            MetricsPort metrics,
            BatchFailureRecorder failureRecorder,
            Clock clock,
            Optional<Tracer> tracer
    ) {
        this.batchRepository = batchRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.discrepancyRepository = discrepancyRepository;
        this.engine = engine;
        this.reportGenerator = reportGenerator;
        this.storagePort = storagePort;
        this.storageSettings = storageSettings;
        this.metrics = metrics;
        this.failureRecorder = failureRecorder;
        this.clock = clock;
        this.tracer = tracer;
    }

    @Transactional
    public PresignResult createPresignedBatch(
            String tenantId,
            LocalDate periodStart,
            LocalDate periodEnd,
            String fileName
    ) {
        if (tenantId == null || !TENANT_ID_PATTERN.matcher(tenantId).matches()) {
            throw new IllegalArgumentException("tenantId must match ^[a-zA-Z0-9_-]{1,64}$");
        }
        if (periodEnd.isBefore(periodStart)) {
            throw new IllegalArgumentException("periodEnd must be on or after periodStart");
        }
        UUID batchId = UUID.randomUUID();
        String sanitizedFileName = sanitizeFileName(fileName);
        String s3Key = "tenants/" + tenantId + "/batches/" + batchId + "/" + sanitizedFileName;

        ReconciliationBatch batch = new ReconciliationBatch(
                batchId,
                tenantId,
                periodStart,
                periodEnd,
                sanitizedFileName,
                s3Key,
                currentTraceId()
        );
        batchRepository.save(batch);

        String uploadUrl = storagePort.createPresignedPutUrl(
                storageSettings.inputBucket(),
                s3Key,
                "text/csv",
                Duration.ofMinutes(storageSettings.presignTtlMinutes())
        );
        return new PresignResult(
                batchId,
                tenantId,
                storageSettings.inputBucket(),
                s3Key,
                uploadUrl,
                storageSettings.presignTtlMinutes()
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public ReconciliationBatch processS3Object(String bucket, String s3Key, String incomingTraceId) throws IOException {
        long startNanos = System.nanoTime();
        ReconciliationBatch batch = batchRepository.findByInputS3Key(s3Key)
                .orElseThrow(() -> new ResourceNotFoundException("No reconciliation batch registered for S3 key: " + s3Key));

        if (batch.isFinalized()) {
            log.info("Skipping already finalized batch {} with status {}", batch.getId(), batch.getStatus());
            return batch;
        }

        String effectiveTraceId = (incomingTraceId != null && !incomingTraceId.isBlank())
                ? incomingTraceId
                : currentTraceId();
        batch.markProcessing(effectiveTraceId);

        String computedSha256 = null;
        try {
            List<LedgerEntry> ledgerEntries = ledgerEntryRepository
                    .findByTenantIdAndEntryDateBetweenOrderByEntryDateAscExternalReferenceAsc(
                            batch.getTenantId(),
                            batch.getPeriodStart(),
                            batch.getPeriodEnd()
                    );

            ReconciliationResult result;
            try (InputStream statementStream = storagePort.getObjectStream(bucket, s3Key)) {
                result = engine.reconcile(batch.getId(), ledgerEntries, statementStream);
            }
            computedSha256 = result.fileSha256();

            Optional<ReconciliationBatch> existing = batchRepository
                    .findByTenantIdAndFileSha256(batch.getTenantId(), computedSha256)
                    .filter(other -> !other.getId().equals(batch.getId()));

            if (existing.isPresent()) {
                return markAsDeduplicated(batch, existing.get(), computedSha256, startNanos);
            }

            return finalizeCompletedBatch(batch, result, startNanos);
        } catch (DataIntegrityViolationException raceEx) {
            if (computedSha256 != null) {
                Optional<ReconciliationBatch> recovered = failureRecorder.tryRecoverConcurrentDeduplication(
                        batch.getId(), batch.getTenantId(), computedSha256, elapsedMs(startNanos)
                );
                if (recovered.isPresent()) {
                    return recovered.get();
                }
            }
            failureRecorder.recordFailure(batch.getId(), raceEx.getMessage());
            throw raceEx;
        } catch (RuntimeException | IOException ex) {
            failureRecorder.recordFailure(batch.getId(), ex.getMessage());
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public List<ReconciliationBatch> listBatches(BatchFilter filter) {
        return batchRepository.findByFilter(filter);
    }

    @Transactional(readOnly = true)
    public ReconciliationBatch getBatch(UUID batchId) {
        return batchRepository.findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Batch not found: " + batchId));
    }

    @Transactional(readOnly = true)
    public List<ReconciliationDiscrepancy> getDiscrepancies(UUID batchId) {
        getBatch(batchId);
        return discrepancyRepository.findByBatchIdOrderByDiscrepancyTypeAscExternalReferenceAsc(batchId);
    }

    @Transactional(readOnly = true)
    public ReportLinks getReportLinks(UUID batchId) {
        ReconciliationBatch batch = getBatch(batchId);
        if (batch.getReportPdfS3Key() == null || batch.getReportCsvS3Key() == null) {
            throw new InvalidBatchStateException(
                    "Reports are not available for batch " + batchId + " (status=" + batch.getStatus() + ")"
            );
        }
        Duration ttl = Duration.ofMinutes(storageSettings.presignTtlMinutes());
        return new ReportLinks(
                batchId,
                storagePort.createPresignedGetUrl(storageSettings.outputBucket(), batch.getReportPdfS3Key(), ttl),
                batch.getReportPdfSha256(),
                storagePort.createPresignedGetUrl(storageSettings.outputBucket(), batch.getReportCsvS3Key(), ttl),
                storageSettings.presignTtlMinutes()
        );
    }

    private ReconciliationBatch markAsDeduplicated(
            ReconciliationBatch duplicate,
            ReconciliationBatch original,
            String checksum,
            long startNanos
    ) {
        long elapsedMs = elapsedMs(startNanos);
        duplicate.markDeduplicated(
                original.getId(),
                original.getReportPdfS3Key(),
                original.getReportPdfSha256(),
                original.getReportCsvS3Key(),
                elapsedMs,
                clock.instant()
        );
        batchRepository.saveAndFlush(duplicate);
        metrics.incrementDeduped();
        log.info("Idempotent consumer deduplicated batch {} against existing batch {} (sha256={})",
                duplicate.getId(), original.getId(), checksum);
        return duplicate;
    }

    private ReconciliationBatch finalizeCompletedBatch(
            ReconciliationBatch batch,
            ReconciliationResult result,
            long startNanos
    ) {
        persistDiscrepancies(batch.getId(), result.discrepancies());

        String pdfKey = "tenants/" + batch.getTenantId() + "/reports/" + batch.getId() + "/reconciliation-report.pdf";
        String csvKey = "tenants/" + batch.getTenantId() + "/reports/" + batch.getId() + "/discrepancies.csv";
        byte[] pdfBytes = reportGenerator.generatePdf(batch, result);
        byte[] csvBytes = reportGenerator.generateCsv(batch, result.discrepancies());
        String pdfSha256 = sha256Hex(pdfBytes);

        storagePort.putObject(storageSettings.outputBucket(), pdfKey, pdfBytes, "application/pdf");
        storagePort.putObject(storageSettings.outputBucket(), csvKey, csvBytes, "text/csv");

        long elapsedMs = elapsedMs(startNanos);
        batch.markCompleted(
                result.fileSha256(),
                result.totalRows(),
                result.matchedCount(),
                result.discrepancyCount(),
                result.matchedAmountCents(),
                result.deltaAmountCents(),
                pdfKey,
                pdfSha256,
                csvKey,
                elapsedMs,
                clock.instant()
        );
        batchRepository.saveAndFlush(batch);

        metrics.recordDuration(elapsedMs);
        metrics.incrementCompleted();
        log.info("Reconciled batch {} (tenant={}, rows={}, matched={}, discrepancies={}, ms={})",
                batch.getId(), batch.getTenantId(), result.totalRows(), result.matchedCount(), result.discrepancyCount(), elapsedMs);
        return batch;
    }

    private void persistDiscrepancies(UUID batchId, List<ReconciliationDiscrepancy> discrepancies) {
        discrepancyRepository.deleteByBatchId(batchId);
        if (discrepancies.isEmpty()) {
            return;
        }
        discrepancyRepository.saveAll(discrepancies);
        for (ReconciliationDiscrepancy discrepancy : discrepancies) {
            metrics.incrementDiscrepancy(discrepancy.getDiscrepancyType());
        }
    }

    private String sha256Hex(byte[] payload) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private String sanitizeFileName(String fileName) {
        String cleaned = fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        return cleaned.isBlank() ? "statement.csv" : cleaned;
    }

    private long elapsedMs(long startNanos) {
        return Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
    }

    private String currentTraceId() {
        return tracer.map(Tracer::currentSpan)
                .map(Span::context)
                .map(ctx -> ctx.traceId())
                .orElse(null);
    }
}
