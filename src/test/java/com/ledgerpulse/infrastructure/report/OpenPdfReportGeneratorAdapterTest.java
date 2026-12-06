package com.ledgerpulse.infrastructure.report;

import com.ledgerpulse.domain.enums.DiscrepancyType;
import com.ledgerpulse.domain.model.ReconciliationBatch;
import com.ledgerpulse.domain.model.ReconciliationDiscrepancy;
import com.ledgerpulse.domain.engine.ReconciliationResult;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OpenPdfReportGeneratorAdapterTest {

    private final OpenPdfReportGeneratorAdapter generator = new OpenPdfReportGeneratorAdapter(
            Clock.fixed(Instant.parse("2026-12-04T15:00:00Z"), ZoneOffset.UTC)
    );

    @Test
    void generatesValidPdfAndEscapedCsvReports() {
        UUID batchId = UUID.randomUUID();
        ReconciliationBatch batch = new ReconciliationBatch(
                batchId,
                "acme-fintech",
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 4),
                "statement.csv",
                "tenants/acme-fintech/batches/" + batchId + "/statement.csv",
                "trace-123"
        );
        ReconciliationDiscrepancy discrepancy = new ReconciliationDiscrepancy(
                batchId,
                "TXN-CARD-9003",
                DiscrepancyType.AMOUNT_MISMATCH,
                42500L,
                41950L,
                -550L,
                "BRL",
                LocalDate.of(2026, 12, 2),
                "Fee deduction, \"MDR\" mismatch"
        );
        ReconciliationResult result = new ReconciliationResult(
                "a".repeat(64),
                5,
                4,
                1,
                100000L,
                -550L,
                List.of(discrepancy)
        );

        byte[] pdf = generator.generatePdf(batch, result);
        byte[] csv = generator.generateCsv(batch, result.discrepancies());

        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(pdf.length).isGreaterThan(500);
        String csvText = new String(csv, StandardCharsets.UTF_8);
        assertThat(csvText).contains("TXN-CARD-9003");
        assertThat(csvText).contains("\"Fee deduction, \"\"MDR\"\" mismatch\"");
    }

    @Test
    void generatesCleanPdfWhenNoDiscrepanciesExist() {
        UUID batchId = UUID.randomUUID();
        ReconciliationBatch batch = new ReconciliationBatch(
                batchId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "clean.csv", "k", null
        );
        ReconciliationResult result = new ReconciliationResult("b".repeat(64), 2, 2, 0, 50000L, 0L, List.of());

        byte[] pdf = generator.generatePdf(batch, result);

        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }

    @Test
    void neutralizesCsvFormulaInjectionPayloads() {
        UUID batchId = UUID.randomUUID();
        ReconciliationBatch batch = new ReconciliationBatch(
                batchId, "acme", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), "s.csv", "k", null
        );
        ReconciliationDiscrepancy formula = new ReconciliationDiscrepancy(
                batchId,
                "=CMD|'/C calc'!A0",
                DiscrepancyType.MISSING_IN_LEDGER,
                null,
                1000L,
                1000L,
                "USD",
                LocalDate.of(2026, 12, 2),
                "+SUM(A1:A2)"
        );

        String csvText = new String(generator.generateCsv(batch, List.of(formula)), StandardCharsets.UTF_8);

        assertThat(csvText).contains("'=CMD|'/C calc'!A0");
        assertThat(csvText).contains("'+SUM(A1:A2)");
    }
}
