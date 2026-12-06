package com.ledgerpulse.domain.engine;

import com.ledgerpulse.domain.enums.DiscrepancyType;
import com.ledgerpulse.domain.model.LedgerEntry;
import com.ledgerpulse.domain.model.ReconciliationDiscrepancy;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ReconciliationEngine {

    private final CsvStatementParser parser;

    public ReconciliationEngine(CsvStatementParser parser) {
        this.parser = parser;
    }

    public ReconciliationResult reconcile(
            UUID batchId,
            List<LedgerEntry> ledgerEntries,
            InputStream statementCsvStream
    ) throws IOException {
        Map<String, LedgerEntry> ledgerByRef = new HashMap<>(ledgerEntries.size());
        for (LedgerEntry entry : ledgerEntries) {
            ledgerByRef.put(entry.getExternalReference(), entry);
        }

        Set<String> seenInStatement = new HashSet<>();
        List<ReconciliationDiscrepancy> discrepancies = new ArrayList<>();
        int[] matchedCount = {0};
        long[] matchedAmountCents = {0L};
        long[] deltaAmountCents = {0L};

        CsvStatementParser.ParseSummary summary = parser.streamAndHash(statementCsvStream, row -> {
            if (!seenInStatement.add(row.externalReference())) {
                deltaAmountCents[0] += row.amountCents();
                discrepancies.add(new ReconciliationDiscrepancy(
                        batchId,
                        row.externalReference(),
                        DiscrepancyType.DUPLICATE_IN_STATEMENT,
                        null,
                        row.amountCents(),
                        row.amountCents(),
                        row.currency(),
                        row.entryDate(),
                        "Duplicate statement row at line " + row.lineNumber()
                ));
                return;
            }

            LedgerEntry ledger = ledgerByRef.remove(row.externalReference());
            if (ledger == null) {
                deltaAmountCents[0] += row.amountCents();
                discrepancies.add(new ReconciliationDiscrepancy(
                        batchId,
                        row.externalReference(),
                        DiscrepancyType.MISSING_IN_LEDGER,
                        null,
                        row.amountCents(),
                        row.amountCents(),
                        row.currency(),
                        row.entryDate(),
                        "Present in bank statement line " + row.lineNumber() + " but absent from internal ledger"
                ));
                return;
            }

            if (ledger.getAmountCents() == row.amountCents()
                    && ledger.getCurrency().equalsIgnoreCase(row.currency())) {
                matchedCount[0]++;
                matchedAmountCents[0] += row.amountCents();
            } else {
                long delta = row.amountCents() - ledger.getAmountCents();
                deltaAmountCents[0] += delta;
                discrepancies.add(new ReconciliationDiscrepancy(
                        batchId,
                        row.externalReference(),
                        DiscrepancyType.AMOUNT_MISMATCH,
                        ledger.getAmountCents(),
                        row.amountCents(),
                        delta,
                        row.currency(),
                        row.entryDate(),
                        "Ledger=" + formatMinorUnits(ledger.getAmountCents()) + " " + ledger.getCurrency()
                                + " vs Statement=" + formatMinorUnits(row.amountCents()) + " " + row.currency()
                ));
            }
        });

        for (LedgerEntry unmatched : ledgerByRef.values()) {
            long delta = -unmatched.getAmountCents();
            deltaAmountCents[0] += delta;
            discrepancies.add(new ReconciliationDiscrepancy(
                    batchId,
                    unmatched.getExternalReference(),
                    DiscrepancyType.MISSING_IN_STATEMENT,
                    unmatched.getAmountCents(),
                    null,
                    delta,
                    unmatched.getCurrency(),
                    unmatched.getEntryDate(),
                    "Recorded in internal ledger (" + unmatched.getChannel() + ") but missing from statement"
            ));
        }

        return new ReconciliationResult(
                summary.sha256(),
                summary.totalRows(),
                matchedCount[0],
                discrepancies.size(),
                matchedAmountCents[0],
                deltaAmountCents[0],
                List.copyOf(discrepancies)
        );
    }

    private String formatMinorUnits(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }
}
