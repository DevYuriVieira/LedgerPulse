package com.ledgerpulse.interfaces.rest;

import com.ledgerpulse.application.DemoScenarioService;
import com.ledgerpulse.application.ReconciliationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/batches/demo")
@ConditionalOnProperty(name = "ledgerpulse.demo.enabled", havingValue = "true")
@Tag(name = "Demo Scenarios", description = "Interactive fintech scenarios for reconciliation, idempotency, and DLQ routing")
public class DemoController {

    public record DemoTriggerRequest(String tenantId, boolean duplicatePrevious) {
    }

    private final DemoScenarioService demoScenarioService;

    public DemoController(DemoScenarioService demoScenarioService) {
        this.demoScenarioService = demoScenarioService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Seed realistic fintech ledger entries and trigger an end-to-end S3 -> SQS reconciliation batch")
    public ReconciliationService.PresignResult triggerDemo(@RequestBody(required = false) DemoTriggerRequest request) {
        String tenantId = (request != null && request.tenantId() != null && !request.tenantId().isBlank())
                ? request.tenantId()
                : "acme-fintech";
        boolean duplicate = request != null && request.duplicatePrevious();
        return demoScenarioService.seedAndTriggerDemo(tenantId, duplicate);
    }

    @PostMapping("/poison-pill")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Upload a corrupted CSV statement to demonstrate SQS retries and automatic DLQ routing")
    public ReconciliationService.PresignResult triggerPoisonPill(@RequestParam(defaultValue = "acme-fintech") String tenantId) {
        return demoScenarioService.triggerPoisonPillDemo(tenantId);
    }
}
