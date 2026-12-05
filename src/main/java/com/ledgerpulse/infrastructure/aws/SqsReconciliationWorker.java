package com.ledgerpulse.infrastructure.aws;

import com.ledgerpulse.application.ReconciliationService;
import com.ledgerpulse.application.S3EventParser;
import com.ledgerpulse.application.port.QueuePort;
import com.ledgerpulse.infrastructure.config.LedgerPulseProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class SqsReconciliationWorker {

    private static final Logger log = LoggerFactory.getLogger(SqsReconciliationWorker.class);

    private final QueuePort queuePort;
    private final S3EventParser eventParser;
    private final ReconciliationService reconciliationService;
    private final LedgerPulseProperties properties;

    public SqsReconciliationWorker(
            QueuePort queuePort,
            S3EventParser eventParser,
            ReconciliationService reconciliationService,
            LedgerPulseProperties properties
    ) {
        this.queuePort = queuePort;
        this.eventParser = eventParser;
        this.reconciliationService = reconciliationService;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${ledgerpulse.aws.sqs.poll-delay-ms:1500}")
    public void pollQueue() {
        if (!properties.aws().sqs().pollEnabled()) {
            return;
        }
        int maxMessages = properties.aws().sqs().maxMessagesPerPoll();
        List<QueuePort.QueueMessage> messages;
        try {
            messages = queuePort.receiveMessages(maxMessages);
        } catch (RuntimeException ex) {
            log.warn("Unable to poll SQS queue: {}", ex.getMessage());
            return;
        }

        for (QueuePort.QueueMessage message : messages) {
            processMessage(message);
        }
    }

    public void processMessage(QueuePort.QueueMessage message) {
        try {
            List<S3EventParser.S3ObjectEvent> events = eventParser.parse(message.body());
            if (events.isEmpty()) {
                queuePort.deleteMessage(message.receiptHandle());
                return;
            }
            String traceId = message.attributes() != null
                    ? message.attributes().getOrDefault("traceparent", null)
                    : null;
            for (S3EventParser.S3ObjectEvent event : events) {
                reconciliationService.processS3Object(event.bucket(), event.key(), traceId);
            }
            queuePort.deleteMessage(message.receiptHandle());
        } catch (Exception ex) {
            log.error("Failed to process SQS message {} (attempt={}): {}",
                    message.messageId(), message.receiveCount(), ex.getMessage());
            queuePort.failMessage(message, ex.getMessage());
        }
    }
}
