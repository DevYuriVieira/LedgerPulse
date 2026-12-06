package com.ledgerpulse.application;

import com.ledgerpulse.application.port.StoragePort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class DemoScenarioService {

    private static final LocalDate DEMO_START = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEMO_END = LocalDate.of(2026, 12, 4);

    private static final String DEFAULT_STATIC_CSV = "external_reference,amount_cents,currency,entry_date\n"
            + "TXN-ACH-9001,149900,USD,2026-12-01\n"
            + "TXN-WIRE-9002,825000,USD,2026-12-02\n"
            + "TXN-CARD-9003,41950,USD,2026-12-02\n"
            + "TXN-FED-9004,199900,USD,2026-12-03\n"
            + "TXN-ACH-9001,149900,USD,2026-12-01\n"
            + "TXN-UNMATCHED-777,73400,USD,2026-12-03\n";

    private final LedgerEntryService ledgerEntryService;
    private final ReconciliationService reconciliationService;
    private final StoragePort storagePort;
    private final ConcurrentHashMap<String, String> lastStatementByTenant = new ConcurrentHashMap<>();

    public DemoScenarioService(
            LedgerEntryService ledgerEntryService,
            ReconciliationService reconciliationService,
            StoragePort storagePort
    ) {
        this.ledgerEntryService = ledgerEntryService;
        this.reconciliationService = reconciliationService;
        this.storagePort = storagePort;
    }

    @Transactional
    public ReconciliationService.PresignResult seedAndTriggerDemo(String tenantId, boolean duplicatePrevious) {
        seedDefaultLedgerEntries(tenantId);

        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String fileName = duplicatePrevious
                ? "bank-statement-replay-" + suffix + ".csv"
                : "bank-statement-" + suffix + ".csv";

        ReconciliationService.PresignResult presign = reconciliationService.createPresignedBatch(
                tenantId, DEMO_START, DEMO_END, fileName
        );

        String csv;
        if (duplicatePrevious) {
            csv = lastStatementByTenant.computeIfAbsent(tenantId, key -> DEFAULT_STATIC_CSV);
        } else {
            csv = "external_reference,amount_cents,currency,entry_date\n"
                    + "TXN-ACH-9001,149900,USD,2026-12-01\n"
                    + "TXN-EXTRA-" + suffix + ",12500,USD,2026-12-04\n"
                    + "TXN-WIRE-9002,825000,USD,2026-12-02\n"
                    + "TXN-CARD-9003,41950,USD,2026-12-02\n"
                    + "TXN-FED-9004,199900,USD,2026-12-03\n"
                    + "TXN-ACH-9001,149900,USD,2026-12-01\n"
                    + "TXN-UNMATCHED-777,73400,USD,2026-12-03\n";
            lastStatementByTenant.put(tenantId, csv);
        }

        storagePort.putObject(
                presign.inputBucket(),
                presign.inputS3Key(),
                csv.getBytes(StandardCharsets.UTF_8),
                "text/csv"
        );
        return presign;
    }

    @Transactional
    public ReconciliationService.PresignResult triggerPoisonPillDemo(String tenantId) {
        ReconciliationService.PresignResult presign = reconciliationService.createPresignedBatch(
                tenantId, DEMO_START, DEMO_END, "corrupted-statement.csv"
        );
        String malformedCsv = "broken_header,bad_col\nTXN-ERR-1,NOT_A_NUMBER,USD,invalid-date\n";
        storagePort.putObject(
                presign.inputBucket(),
                presign.inputS3Key(),
                malformedCsv.getBytes(StandardCharsets.UTF_8),
                "text/csv"
        );
        return presign;
    }

    private void seedDefaultLedgerEntries(String tenantId) {
        ledgerEntryService.ensureExists(tenantId, "TXN-ACH-9001", 149900L, "USD", LocalDate.of(2026, 12, 1), "ACH", "Acme Cloud Services");
        ledgerEntryService.ensureExists(tenantId, "TXN-WIRE-9002", 825000L, "USD", LocalDate.of(2026, 12, 2), "WIRE", "Global Logistics Inc");
        ledgerEntryService.ensureExists(tenantId, "TXN-CARD-9003", 42500L, "USD", LocalDate.of(2026, 12, 2), "CARD", "Stripe Settlement US");
        ledgerEntryService.ensureExists(tenantId, "TXN-FED-9004", 199900L, "USD", LocalDate.of(2026, 12, 3), "FEDNOW", "North Grid Utilities");
        ledgerEntryService.ensureExists(tenantId, "TXN-ACH-9005", 58000L, "USD", LocalDate.of(2026, 12, 4), "ACH", "Delta SaaS Billing");
    }
}
