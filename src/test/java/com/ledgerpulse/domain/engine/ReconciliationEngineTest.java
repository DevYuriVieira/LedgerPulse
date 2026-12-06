package com.ledgerpulse.domain.engine;

import com.ledgerpulse.domain.enums.DiscrepancyType;
import com.ledgerpulse.domain.model.LedgerEntry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReconciliationEngineTest {

    private final ReconciliationEngine engine = new ReconciliationEngine(new CsvStatementParser());

    @Nested
    @DisplayName("Reconciliation classification")
    class ClassificationTests {

        @Test
        void reconcilesMatchedAndAllFourDiscrepancyTypes() throws Exception {
            UUID batchId = UUID.randomUUID();
            List<LedgerEntry> ledger = List.of(
                    new LedgerEntry(UUID.randomUUID(), "acme", "TXN-1", 10000, "BRL", LocalDate.of(2026, 12, 1), "PIX", "Alpha"),
                    new LedgerEntry(UUID.randomUUID(), "acme", "TXN-2", 25000, "BRL", LocalDate.of(2026, 12, 1), "TED", "Beta"),
                    new LedgerEntry(UUID.randomUUID(), "acme", "TXN-3", 5000, "BRL", LocalDate.of(2026, 12, 2), "CARD", "Gamma")
            );

            String csv = """
                    \uFEFFexternal_reference,amount_cents,currency,entry_date
                    TXN-1,10000,BRL,2026-12-01

                    TXN-1,10000,BRL,2026-12-01
                    TXN-2,24500,BRL,2026-12-01
                    TXN-999,7000,BRL,2026-12-02
                    """;

            ReconciliationResult result = engine.reconcile(
                    batchId,
                    ledger,
                    new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8))
            );

            assertThat(result.fileSha256()).hasSize(64);
            assertThat(result.totalRows()).isEqualTo(4);
            assertThat(result.matchedCount()).isEqualTo(1);
            assertThat(result.matchedAmountCents()).isEqualTo(10000L);
            assertThat(result.discrepancyCount()).isEqualTo(4);
            assertThat(result.discrepancies())
                    .extracting(d -> d.getDiscrepancyType())
                    .containsExactlyInAnyOrder(
                            DiscrepancyType.DUPLICATE_IN_STATEMENT,
                            DiscrepancyType.AMOUNT_MISMATCH,
                            DiscrepancyType.MISSING_IN_LEDGER,
                            DiscrepancyType.MISSING_IN_STATEMENT
                    );
            assertThat(result.discrepancies())
                    .filteredOn(d -> d.getDiscrepancyType() == DiscrepancyType.AMOUNT_MISMATCH)
                    .singleElement()
                    .extracting(d -> d.getDetails())
                    .isEqualTo("Ledger=250.00 BRL vs Statement=245.00 BRL");
        }

        @Test
        void flagsCurrencyMismatchAsAmountMismatch() throws Exception {
            UUID batchId = UUID.randomUUID();
            List<LedgerEntry> ledger = List.of(
                    new LedgerEntry(UUID.randomUUID(), "acme", "TXN-FX", 10000, "BRL", LocalDate.of(2026, 12, 1), "WIRE", "FX Desk")
            );
            String csv = "external_reference,amount_cents,currency,entry_date\nTXN-FX,10000,USD,2026-12-01\n";

            ReconciliationResult result = engine.reconcile(
                    batchId,
                    ledger,
                    new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8))
            );

            assertThat(result.matchedCount()).isZero();
            assertThat(result.discrepancies()).hasSize(1);
            assertThat(result.discrepancies().get(0).getDiscrepancyType()).isEqualTo(DiscrepancyType.AMOUNT_MISMATCH);
        }
    }

    @Nested
    @DisplayName("CSV validation")
    class ValidationTests {

        @ParameterizedTest
        @ValueSource(strings = {
                "",
                "wrong,header\nTXN-1,100,BRL,2026-12-01\n",
                "external_reference,amount_cents,currency,entry_date\n,100,BRL,2026-12-01\n",
                "external_reference,amount_cents,currency,entry_date\nTXN-1,NOT_A_NUMBER,BRL,2026-12-01\n",
                "external_reference,amount_cents,currency,entry_date\nTXN-1,100,REAL,2026-12-01\n",
                "external_reference,amount_cents,currency,entry_date\nTXN-1,100,BRL,12/01/2026\n"
        })
        void rejectsMalformedCsvPayloads(String payload) {
            assertThatThrownBy(() -> engine.reconcile(
                    UUID.randomUUID(),
                    List.of(),
                    new ByteArrayInputStream(payload.getBytes(StandardCharsets.UTF_8))
            )).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
