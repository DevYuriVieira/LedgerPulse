package com.ledgerpulse.application.port;

import com.ledgerpulse.domain.model.ReconciliationBatch;
import com.ledgerpulse.domain.model.ReconciliationDiscrepancy;
import com.ledgerpulse.domain.engine.ReconciliationResult;

import java.util.List;

public interface ReportGeneratorPort {

    byte[] generatePdf(ReconciliationBatch batch, ReconciliationResult result);

    byte[] generateCsv(ReconciliationBatch batch, List<ReconciliationDiscrepancy> discrepancies);
}
