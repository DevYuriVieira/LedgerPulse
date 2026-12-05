package com.ledgerpulse.interfaces.rest;

import com.ledgerpulse.application.DlqOperationsService;
import com.ledgerpulse.application.port.QueuePort;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Queue & DLQ Operations", description = "Inspect SQS queue depth, Dead-Letter Queue messages, and trigger DLQ Redrive")
public class DlqController {

    public record RedriveResponse(int redrivenCount) {
    }

    private final DlqOperationsService dlqOperationsService;

    public DlqController(DlqOperationsService dlqOperationsService) {
        this.dlqOperationsService = dlqOperationsService;
    }

    @GetMapping("/queue/stats")
    @Operation(summary = "Get approximate message counts for main SQS queue and DLQ")
    public QueuePort.QueueStats stats() {
        return dlqOperationsService.getQueueStats();
    }

    @GetMapping("/dlq")
    @Operation(summary = "Peek messages currently sitting in the Dead-Letter Queue")
    public List<QueuePort.QueueMessage> listDlq(@RequestParam(defaultValue = "10") int maxMessages) {
        return dlqOperationsService.peekDlq(maxMessages);
    }

    @PostMapping("/dlq/redrive")
    @Operation(summary = "Redrive failed messages from the Dead-Letter Queue back to the main SQS queue")
    public RedriveResponse redrive(@RequestParam(defaultValue = "10") int maxMessages) {
        return new RedriveResponse(dlqOperationsService.redriveDlq(maxMessages));
    }
}
