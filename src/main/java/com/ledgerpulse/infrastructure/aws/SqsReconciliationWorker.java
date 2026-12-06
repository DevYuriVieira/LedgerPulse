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
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class SqsReconciliationWorker {

    private static final Logger log = LoggerFactory.getLogger(SqsReconciliationWorker.class);
    private static final Pattern W3C_TRACEPARENT = Pattern.compile(
            "^00-([0-9a-fA-F]{32})-[0-9a-fA-F]{16}-[0-9a-fA-F]{2}$"
    );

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
            String rawTrace = message.attributes() != null
                    ? message.attributes().getOrDefault("traceparent", null)
                    : null;
            String traceId = normalizeTraceId(rawTrace);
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

    private String normalizeTraceId(String rawTrace) {
        if (rawTrace == null || rawTrace.isBlank()) {
            return null;
        }
        String trimmed = rawTrace.trim();
        Matcher matcher = W3C_TRACEPARENT.matcher(trimmed);
        if (matcher.matches()) {
            return matcher.group(1).toLowerCase(Locale.ROOT);
        }
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }
}
