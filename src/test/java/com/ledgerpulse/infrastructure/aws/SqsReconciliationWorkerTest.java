package com.ledgerpulse.infrastructure.aws;

import com.ledgerpulse.application.ReconciliationService;
import com.ledgerpulse.application.S3EventParser;
import com.ledgerpulse.application.port.QueuePort;
import com.ledgerpulse.infrastructure.config.LedgerPulseProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SqsReconciliationWorkerTest {

    @Mock
    private QueuePort queuePort;

    @Mock
    private S3EventParser eventParser;

    @Mock
    private ReconciliationService reconciliationService;

    @Test
    void doesNotPollQueueWhenPollingIsDisabled() {
        SqsReconciliationWorker worker = new SqsReconciliationWorker(
                queuePort, eventParser, reconciliationService, properties(false)
        );

        worker.pollQueue();

        verifyNoInteractions(queuePort, eventParser, reconciliationService);
    }

    @Test
    void processesS3EventsWithTraceparentAndDeletesMessageOnSuccess() throws Exception {
        SqsReconciliationWorker worker = new SqsReconciliationWorker(
                queuePort, eventParser, reconciliationService, properties(true)
        );
        QueuePort.QueueMessage message = new QueuePort.QueueMessage(
                "msg-1",
                "receipt-1",
                "{\"Records\":[]}",
                1,
                Map.of("traceparent", "00-abc-def-01")
        );
        when(queuePort.receiveMessages(5)).thenReturn(List.of(message));
        when(eventParser.parse(message.body())).thenReturn(List.of(
                new S3EventParser.S3ObjectEvent("statements-in", "tenants/acme/file.csv", "ObjectCreated:Put")
        ));

        worker.pollQueue();

        verify(reconciliationService).processS3Object("statements-in", "tenants/acme/file.csv", "00-abc-def-01");
        verify(queuePort).deleteMessage("receipt-1");
        verify(queuePort, never()).failMessage(message, null);
    }

    @Test
    void extracts32CharTraceIdFromStandardW3cTraceparent() throws Exception {
        SqsReconciliationWorker worker = new SqsReconciliationWorker(
                queuePort, eventParser, reconciliationService, properties(true)
        );
        QueuePort.QueueMessage message = new QueuePort.QueueMessage(
                "msg-w3c",
                "receipt-w3c",
                "{\"Records\":[]}",
                1,
                Map.of("traceparent", "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01")
        );
        when(eventParser.parse(message.body())).thenReturn(List.of(
                new S3EventParser.S3ObjectEvent("statements-in", "tenants/acme/file.csv", "ObjectCreated:Put")
        ));

        worker.processMessage(message);

        verify(reconciliationService).processS3Object(
                "statements-in",
                "tenants/acme/file.csv",
                "4bf92f3577b34da6a3ce929d0e0e4736"
        );
        verify(queuePort).deleteMessage("receipt-w3c");
    }

    @Test
    void deletesMessageWithoutProcessingWhenEventListIsEmpty() {
        SqsReconciliationWorker worker = new SqsReconciliationWorker(
                queuePort, eventParser, reconciliationService, properties(true)
        );
        QueuePort.QueueMessage message = new QueuePort.QueueMessage(
                "msg-test", "receipt-test", "{\"Event\":\"s3:TestEvent\"}", 1, Map.of()
        );
        when(eventParser.parse(message.body())).thenReturn(List.of());

        worker.processMessage(message);

        verifyNoInteractions(reconciliationService);
        verify(queuePort).deleteMessage("receipt-test");
    }

    @Test
    void delegatesFailureToQueuePortOnProcessingException() throws Exception {
        SqsReconciliationWorker worker = new SqsReconciliationWorker(
                queuePort, eventParser, reconciliationService, properties(true)
        );
        QueuePort.QueueMessage message = new QueuePort.QueueMessage(
                "msg-fail", "receipt-fail", "{\"Records\":[]}", 2, Map.of()
        );
        when(eventParser.parse(message.body())).thenReturn(List.of(
                new S3EventParser.S3ObjectEvent("statements-in", "tenants/acme/bad.csv", "ObjectCreated:Put")
        ));
        doThrow(new IllegalArgumentException("Invalid CSV header"))
                .when(reconciliationService)
                .processS3Object("statements-in", "tenants/acme/bad.csv", null);

        worker.processMessage(message);

        verify(queuePort).failMessage(message, "Invalid CSV header");
        verify(queuePort, never()).deleteMessage("receipt-fail");
    }

    private LedgerPulseProperties properties(boolean pollEnabled) {
        return new LedgerPulseProperties(
                new LedgerPulseProperties.Aws(
                        "aws",
                        "us-east-1",
                        "",
                        "",
                        "",
                        new LedgerPulseProperties.S3("statements-in", "reports-out", 15),
                        new LedgerPulseProperties.Sqs("https://sqs/main", "https://sqs/dlq", pollEnabled, 1000, 5, 60, 3)
                ),
                new LedgerPulseProperties.Security("", 240),
                new LedgerPulseProperties.Demo(false)
        );
    }
}
