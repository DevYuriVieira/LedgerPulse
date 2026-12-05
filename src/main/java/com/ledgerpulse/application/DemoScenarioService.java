package com.ledgerpulse.application;

import com.ledgerpulse.application.port.StoragePort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;

@Service
public class DemoScenarioService {

    private static final LocalDate DEMO_START = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEMO_END = LocalDate.of(2026, 12, 4);

    private final LedgerEntryService ledgerEntryService;
    private final ReconciliationService reconciliationService;
    private final StoragePort storagePort;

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

        String suffix = duplicatePrevious ? "static" : UUID.randomUUID().toString().substring(0, 6);
        String fileName = "bank-statement-" + suffix + ".csv";
        ReconciliationService.PresignResult presign = reconciliationService.createPresignedBatch(
                tenantId, DEMO_START, DEMO_END, fileName
        );

        String extraLine = duplicatePrevious
                ? "TXN-PIX-9001,149900,BRL,2026-12-01\n"
                : "TXN-PIX-9001,149900,BRL,2026-12-01\nTXN-EXTRA-" + suffix + ",12500,BRL,2026-12-04\n";

        String csv = "external_reference,amount_cents,currency,entry_date\n"
                + extraLine
                + "TXN-TED-9002,825000,BRL,2026-12-02\n"
                + "TXN-CARD-9003,41950,BRL,2026-12-02\n"
                + "TXN-BOL-9004,199900,BRL,2026-12-03\n"
                + "TXN-PIX-9001,149900,BRL,2026-12-01\n"
                + "TXN-UNMATCHED-777,73400,BRL,2026-12-03\n";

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
        String malformedCsv = "broken_header,bad_col\nTXN-ERR-1,NOT_A_NUMBER,BRL,invalid-date\n";
        storagePort.putObject(
                presign.inputBucket(),
                presign.inputS3Key(),
                malformedCsv.getBytes(StandardCharsets.UTF_8),
                "text/csv"
        );
        return presign;
    }

    private void seedDefaultLedgerEntries(String tenantId) {
        ledgerEntryService.ensureExists(tenantId, "TXN-PIX-9001", 149900L, "BRL", LocalDate.of(2026, 12, 1), "PIX", "Acme Cloud Services");
        ledgerEntryService.ensureExists(tenantId, "TXN-TED-9002", 825000L, "BRL", LocalDate.of(2026, 12, 2), "TED", "Global Logistics SA");
        ledgerEntryService.ensureExists(tenantId, "TXN-CARD-9003", 42500L, "BRL", LocalDate.of(2026, 12, 2), "CARD", "Stripe Settlement BR");
        ledgerEntryService.ensureExists(tenantId, "TXN-BOL-9004", 199900L, "BRL", LocalDate.of(2026, 12, 3), "BOLETO", "Norte Energia Ltda");
        ledgerEntryService.ensureExists(tenantId, "TXN-PIX-9005", 58000L, "BRL", LocalDate.of(2026, 12, 4), "PIX", "Delta SaaS Billing");
    }
}
