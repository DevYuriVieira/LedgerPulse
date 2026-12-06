package com.ledgerpulse.interfaces.rest;

import com.ledgerpulse.application.ReconciliationService;
import com.ledgerpulse.application.port.BatchFilter;
import com.ledgerpulse.domain.enums.BatchStatus;
import com.ledgerpulse.interfaces.rest.dto.BatchResponse;
import com.ledgerpulse.interfaces.rest.dto.DiscrepancyResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/batches")
@Tag(name = "Reconciliation Batches", description = "Presigned S3 claim-check ingestion, reconciliation status, discrepancies, and PDF/CSV reports")
public class BatchController {

    public record PresignBatchRequest(
            @NotBlank @Size(max = 64) @Pattern(regexp = "^[a-zA-Z0-9_-]{1,64}$", message = "must contain only letters, digits, hyphens, or underscores") String tenantId,
            @NotNull LocalDate periodStart,
            @NotNull LocalDate periodEnd,
            @NotBlank @Size(max = 255) String fileName
    ) {
    }

    private final ReconciliationService reconciliationService;

    public BatchController(ReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @PostMapping("/presign")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Generate an S3 Presigned PUT URL for direct CSV statement upload (Claim-Check)")
    public ReconciliationService.PresignResult presign(@Valid @RequestBody PresignBatchRequest request) {
        return reconciliationService.createPresignedBatch(
                request.tenantId(),
                request.periodStart(),
                request.periodEnd(),
                request.fileName()
        );
    }

    @GetMapping
    @Operation(summary = "List reconciliation batches with dynamic filters")
    public List<BatchResponse> list(
            @RequestParam(required = false) String tenantId,
            @RequestParam(required = false) BatchStatus status,
            @RequestParam(required = false) LocalDate periodStart,
            @RequestParam(required = false) LocalDate periodEnd
    ) {
        BatchFilter filter = new BatchFilter(tenantId, status, periodStart, periodEnd);
        return reconciliationService.listBatches(filter).stream()
                .map(BatchResponse::from)
                .toList();
    }

    @GetMapping("/{batchId}")
    @Operation(summary = "Get reconciliation batch details")
    public BatchResponse get(@PathVariable UUID batchId) {
        return BatchResponse.from(reconciliationService.getBatch(batchId));
    }

    @GetMapping("/{batchId}/discrepancies")
    @Operation(summary = "List discrepancies detected for a batch")
    public List<DiscrepancyResponse> discrepancies(@PathVariable UUID batchId) {
        return reconciliationService.getDiscrepancies(batchId).stream()
                .map(DiscrepancyResponse::from)
                .toList();
    }

    @GetMapping("/{batchId}/reports")
    @Operation(summary = "Generate S3 Presigned GET URLs for PDF and CSV reconciliation reports")
    public ReconciliationService.ReportLinks reports(@PathVariable UUID batchId) {
        return reconciliationService.getReportLinks(batchId);
    }
}
