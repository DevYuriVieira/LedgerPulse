package com.ledgerpulse.application;

import com.ledgerpulse.application.port.BatchRepositoryPort;
import com.ledgerpulse.application.port.DiscrepancyRepositoryPort;
import com.ledgerpulse.application.port.LedgerEntryRepositoryPort;
import com.ledgerpulse.application.port.MetricsPort;
import com.ledgerpulse.application.port.ReportGeneratorPort;
import com.ledgerpulse.application.port.StoragePort;
import com.ledgerpulse.application.port.StorageSettings;
import com.ledgerpulse.domain.engine.ReconciliationEngine;
import com.ledgerpulse.domain.engine.ReconciliationResult;
import com.ledgerpulse.domain.enums.BatchStatus;
import com.ledgerpulse.domain.enums.DiscrepancyType;
import com.ledgerpulse.domain.exception.InvalidBatchStateException;
import com.ledgerpulse.domain.exception.ResourceNotFoundException;
import com.ledgerpulse.domain.model.LedgerEntry;
import com.ledgerpulse.domain.model.ReconciliationBatch;
import com.ledgerpulse.domain.model.ReconciliationDiscrepancy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReconciliationServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-04T15:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private BatchRepositoryPort batchRepository;

    @Mock
    private LedgerEntryRepositoryPort ledgerEntryRepository;

    @Mock
    private DiscrepancyRepositoryPort discrepancyRepository;

    @Mock
    private ReconciliationEngine engine;

    @Mock
    private ReportGeneratorPort reportGenerator;

    @Mock
    private StoragePort storagePort;

    @Mock
    private MetricsPort metrics;

    @Mock
    private BatchFailureRecorder failureRecorder;

    private ReconciliationService service;

    @BeforeEach
    void setUp() {
        service = new ReconciliationService(
                batchRepository,
                ledgerEntryRepository,
                discrepancyRepository,
                engine,
                reportGenerator,
                storagePort,
                new StorageSettings("statements-in", "reports-out", 15),
                metrics,
                failureRecorder,
                FIXED_CLOCK,
                Optional.empty()
        );
    }

    @Nested
    @DisplayName("createPresignedBatch")
    class CreatePresignedBatchTests {

        @Test
        void createsBatchSanitizesFileNameAndReturnsPresignedUrl() {
            when(storagePort.createPresignedPutUrl(eq("statements-in"), any(), eq("text/csv"), eq(Duration.ofMinutes(15))))
                    .thenReturn("https://s3.amazonaws.com/presigned-put");

            ReconciliationService.PresignResult result = service.createPresignedBatch(
                    "acme",
                    LocalDate.of(2026, 12, 1),
                    LocalDate.of(2026, 12, 4),
                    "bank statement (dec).csv"
            );

            ArgumentCaptor<ReconciliationBatch> batchCaptor = ArgumentCaptor.forClass(ReconciliationBatch.class);
            verify(batchRepository).save(batchCaptor.capture());

            ReconciliationBatch saved = batchCaptor.getValue();
            assertThat(saved.getStatus()).isEqualTo(BatchStatus.AWAITING_UPLOAD);
            assertThat(saved.getFileName()).isEqualTo("bank_statement__dec_.csv");
            assertThat(result.uploadUrl()).isEqualTo("https://s3.amazonaws.com/presigned-put");
            assertThat(result.expiresInMinutes()).isEqualTo(15);
        }

        @Test
        void rejectsInvertedDateRange() {
            assertThatThrownBy(() -> service.createPresignedBatch(
                    "acme",
                    LocalDate.of(2026, 12, 5),
                    LocalDate.of(2026, 12, 1),
                    "statement.csv"
            )).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("periodEnd");

            verifyNoInteractions(batchRepository, storagePort);
        }

        @Test
        void rejectsPathTraversalTenantId() {
            assertThatThrownBy(() -> service.createPresignedBatch(
                    "../evil",
                    LocalDate.of(2026, 12, 1),
                    LocalDate.of(2026, 12, 4),
                    "statement.csv"
            )).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("tenantId");

            verifyNoInteractions(batchRepository, storagePort);
        }
    }

    @Nested
    @DisplayName("processS3Object")
    class ProcessS3ObjectTests {

        @Test
        void reconcilesSinglePassUploadsSignedReportsAndRecordsMetrics() throws Exception {
            UUID batchId = UUID.randomUUID();
            String s3Key = "tenants/acme/batches/" + batchId + "/statement.csv";
            ReconciliationBatch batch = new ReconciliationBatch(
                    batchId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "statement.csv", s3Key, null
            );
            String sha = "a".repeat(64);
            LedgerEntry entry = new LedgerEntry(UUID.randomUUID(), "acme", "TXN-1", 10000L, "BRL", LocalDate.of(2026, 12, 1), "PIX", "Partner");
            ReconciliationDiscrepancy discrepancy = new ReconciliationDiscrepancy(
                    batchId, "TXN-2", DiscrepancyType.MISSING_IN_LEDGER, null, 5000L, 5000L, "BRL", LocalDate.of(2026, 12, 2), "Missing"
            );
            ReconciliationResult engineResult = new ReconciliationResult(sha, 2, 1, 1, 10000L, 5000L, List.of(discrepancy));

            when(batchRepository.findByInputS3Key(s3Key)).thenReturn(Optional.of(batch));
            when(storagePort.getObjectStream("statements-in", s3Key))
                    .thenReturn(new ByteArrayInputStream("csv".getBytes(StandardCharsets.UTF_8)));
            when(batchRepository.findByTenantIdAndFileSha256("acme", sha)).thenReturn(Optional.empty());
            when(ledgerEntryRepository.findByTenantIdAndEntryDateBetweenOrderByEntryDateAscExternalReferenceAsc(
                    "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4)
            )).thenReturn(List.of(entry));
            when(engine.reconcile(eq(batchId), eq(List.of(entry)), any())).thenReturn(engineResult);
            when(reportGenerator.generatePdf(batch, engineResult)).thenReturn("PDF".getBytes(StandardCharsets.UTF_8));
            when(reportGenerator.generateCsv(batch, List.of(discrepancy))).thenReturn("CSV".getBytes(StandardCharsets.UTF_8));

            ReconciliationBatch result = service.processS3Object("statements-in", s3Key, "00-traceid-spanid-01");

            assertThat(result.getStatus()).isEqualTo(BatchStatus.COMPLETED);
            assertThat(result.getFileSha256()).isEqualTo(sha);
            assertThat(result.getReportPdfSha256()).hasSize(64);
            assertThat(result.getCompletedAt()).isEqualTo(FIXED_NOW);
            assertThat(result.getTraceId()).isEqualTo("00-traceid-spanid-01");
            verify(storagePort).getObjectStream("statements-in", s3Key);
            verify(discrepancyRepository).deleteByBatchId(batchId);
            verify(discrepancyRepository).saveAll(List.of(discrepancy));
            verify(storagePort).putObject(eq("reports-out"), eq("tenants/acme/reports/" + batchId + "/reconciliation-report.pdf"), any(), eq("application/pdf"));
            verify(storagePort).putObject(eq("reports-out"), eq("tenants/acme/reports/" + batchId + "/discrepancies.csv"), any(), eq("text/csv"));
            verify(metrics).incrementDiscrepancy(DiscrepancyType.MISSING_IN_LEDGER);
            verify(metrics).recordDuration(anyLong());
            verify(metrics).incrementCompleted();
        }

        @Test
        void deduplicatesWhenIdenticalSha256AlreadyProcessedForTenant() throws Exception {
            UUID originalId = UUID.randomUUID();
            UUID duplicateId = UUID.randomUUID();
            String s3Key = "tenants/acme/batches/" + duplicateId + "/copy.csv";
            String sha = "b".repeat(64);
            String pdfSha = "f".repeat(64);

            ReconciliationBatch original = new ReconciliationBatch(
                    originalId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "orig.csv", "orig-key", null
            );
            original.markCompleted(sha, 3, 3, 0, 30000L, 0L, "pdf-orig", pdfSha, "csv-orig", 12L, FIXED_NOW);

            ReconciliationBatch duplicate = new ReconciliationBatch(
                    duplicateId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "copy.csv", s3Key, null
            );

            when(batchRepository.findByInputS3Key(s3Key)).thenReturn(Optional.of(duplicate));
            when(ledgerEntryRepository.findByTenantIdAndEntryDateBetweenOrderByEntryDateAscExternalReferenceAsc(
                    "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4)
            )).thenReturn(List.of());
            when(storagePort.getObjectStream("statements-in", s3Key))
                    .thenReturn(new ByteArrayInputStream("csv".getBytes(StandardCharsets.UTF_8)));
            when(engine.reconcile(eq(duplicateId), eq(List.of()), any()))
                    .thenReturn(new ReconciliationResult(sha, 3, 3, 0, 30000L, 0L, List.of()));
            when(batchRepository.findByTenantIdAndFileSha256("acme", sha)).thenReturn(Optional.of(original));

            ReconciliationBatch result = service.processS3Object("statements-in", s3Key, null);

            assertThat(result.getStatus()).isEqualTo(BatchStatus.DEDUPLICATED);
            assertThat(result.getReportPdfS3Key()).isEqualTo("pdf-orig");
            assertThat(result.getReportPdfSha256()).isEqualTo(pdfSha);
            assertThat(result.getReportCsvS3Key()).isEqualTo("csv-orig");
            verifyNoInteractions(reportGenerator, discrepancyRepository);
            verify(metrics).incrementDeduped();
            verify(metrics, never()).incrementCompleted();
        }

        @Test
        void recoversConcurrentSha256RaceIntoDeduplicatedBatch() throws Exception {
            UUID batchId = UUID.randomUUID();
            String s3Key = "tenants/acme/batches/" + batchId + "/race.csv";
            String sha = "e".repeat(64);
            ReconciliationBatch batch = new ReconciliationBatch(
                    batchId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "race.csv", s3Key, null
            );
            ReconciliationBatch recoveredBatch = new ReconciliationBatch(
                    batchId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "race.csv", s3Key, null
            );
            recoveredBatch.markDeduplicated(UUID.randomUUID(), "pdf", "pdfsha", "csv", 5L, FIXED_NOW);

            when(batchRepository.findByInputS3Key(s3Key)).thenReturn(Optional.of(batch));
            when(ledgerEntryRepository.findByTenantIdAndEntryDateBetweenOrderByEntryDateAscExternalReferenceAsc(any(), any(), any()))
                    .thenReturn(List.of());
            when(storagePort.getObjectStream("statements-in", s3Key))
                    .thenReturn(new ByteArrayInputStream("csv".getBytes(StandardCharsets.UTF_8)));
            when(engine.reconcile(eq(batchId), eq(List.of()), any()))
                    .thenReturn(new ReconciliationResult(sha, 1, 1, 0, 100L, 0L, List.of()));
            when(batchRepository.findByTenantIdAndFileSha256("acme", sha)).thenReturn(Optional.empty());
            when(reportGenerator.generatePdf(any(), any())).thenReturn("PDF".getBytes(StandardCharsets.UTF_8));
            when(reportGenerator.generateCsv(any(), any())).thenReturn("CSV".getBytes(StandardCharsets.UTF_8));
            when(batchRepository.saveAndFlush(batch)).thenThrow(new DataIntegrityViolationException("uq_batch_tenant_sha256"));
            when(failureRecorder.tryRecoverConcurrentDeduplication(eq(batchId), eq("acme"), eq(sha), anyLong()))
                    .thenReturn(Optional.of(recoveredBatch));

            ReconciliationBatch result = service.processS3Object("statements-in", s3Key, null);

            assertThat(result.getStatus()).isEqualTo(BatchStatus.DEDUPLICATED);
            verify(failureRecorder, never()).recordFailure(any(), any());
        }

        @Test
        void skipsAlreadyFinalizedBatchWithoutReprocessing() throws Exception {
            UUID batchId = UUID.randomUUID();
            String s3Key = "tenants/acme/batches/" + batchId + "/done.csv";
            ReconciliationBatch batch = new ReconciliationBatch(
                    batchId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "done.csv", s3Key, null
            );
            batch.markCompleted("c".repeat(64), 1, 1, 0, 1000L, 0L, "pdf", "pdfsha", "csv", 5L, FIXED_NOW);

            when(batchRepository.findByInputS3Key(s3Key)).thenReturn(Optional.of(batch));

            ReconciliationBatch result = service.processS3Object("statements-in", s3Key, null);

            assertThat(result.getStatus()).isEqualTo(BatchStatus.COMPLETED);
            verifyNoInteractions(storagePort, engine, metrics);
        }

        @Test
        void delegatesFailurePersistenceToRequiresNewRecorderOnError() throws Exception {
            UUID batchId = UUID.randomUUID();
            String s3Key = "tenants/acme/batches/" + batchId + "/bad.csv";
            ReconciliationBatch batch = new ReconciliationBatch(
                    batchId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "bad.csv", s3Key, null
            );

            when(batchRepository.findByInputS3Key(s3Key)).thenReturn(Optional.of(batch));
            when(ledgerEntryRepository.findByTenantIdAndEntryDateBetweenOrderByEntryDateAscExternalReferenceAsc(any(), any(), any()))
                    .thenReturn(List.of());
            when(storagePort.getObjectStream("statements-in", s3Key))
                    .thenReturn(new ByteArrayInputStream("bad".getBytes(StandardCharsets.UTF_8)));
            when(engine.reconcile(eq(batchId), eq(List.of()), any())).thenThrow(new IOException("S3 stream interrupted"));

            assertThatThrownBy(() -> service.processS3Object("statements-in", s3Key, null))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("S3 stream interrupted");

            verify(failureRecorder).recordFailure(batchId, "S3 stream interrupted");
        }

        @Test
        void throwsResourceNotFoundForUnregisteredS3Key() {
            when(batchRepository.findByInputS3Key("unknown/key.csv")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.processS3Object("statements-in", "unknown/key.csv", null))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("getReportLinks")
    class GetReportLinksTests {

        @Test
        void returnsPresignedGetUrlsAndPdfShaForCompletedBatch() {
            UUID batchId = UUID.randomUUID();
            ReconciliationBatch batch = new ReconciliationBatch(
                    batchId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "ok.csv", "in-key", null
            );
            batch.markCompleted("d".repeat(64), 1, 1, 0, 1000L, 0L, "reports/r.pdf", "9".repeat(64), "reports/r.csv", 10L, FIXED_NOW);

            when(batchRepository.findById(batchId)).thenReturn(Optional.of(batch));
            when(storagePort.createPresignedGetUrl("reports-out", "reports/r.pdf", Duration.ofMinutes(15)))
                    .thenReturn("https://s3/pdf");
            when(storagePort.createPresignedGetUrl("reports-out", "reports/r.csv", Duration.ofMinutes(15)))
                    .thenReturn("https://s3/csv");

            ReconciliationService.ReportLinks links = service.getReportLinks(batchId);

            assertThat(links.pdfUrl()).isEqualTo("https://s3/pdf");
            assertThat(links.reportPdfSha256()).isEqualTo("9".repeat(64));
            assertThat(links.csvUrl()).isEqualTo("https://s3/csv");
            assertThat(links.expiresInMinutes()).isEqualTo(15);
        }

        @Test
        void throwsInvalidBatchStateWhenReportsNotReady() {
            UUID batchId = UUID.randomUUID();
            ReconciliationBatch pending = new ReconciliationBatch(
                    batchId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "pending.csv", "in-key", null
            );
            when(batchRepository.findById(batchId)).thenReturn(Optional.of(pending));

            assertThatThrownBy(() -> service.getReportLinks(batchId))
                    .isInstanceOf(InvalidBatchStateException.class);
        }
    }
}
