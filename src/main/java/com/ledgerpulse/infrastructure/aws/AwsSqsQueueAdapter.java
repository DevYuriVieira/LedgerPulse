package com.ledgerpulse.infrastructure.aws;

import com.ledgerpulse.application.port.QueuePort;
import com.ledgerpulse.infrastructure.config.LedgerPulseProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "ledgerpulse.aws.mode", havingValue = "aws", matchIfMissing = true)
public class AwsSqsQueueAdapter implements QueuePort {

    private final SqsClient sqsClient;
    private final LedgerPulseProperties properties;

    public AwsSqsQueueAdapter(SqsClient sqsClient, LedgerPulseProperties properties) {
        this.sqsClient = sqsClient;
        this.properties = properties;
    }

    @Override
    public String sendMessage(String body, Map<String, String> attributes) {
        Map<String, MessageAttributeValue> sqsAttrs = new HashMap<>();
        if (attributes != null) {
            attributes.forEach((k, v) -> sqsAttrs.put(k, MessageAttributeValue.builder()
                    .dataType("String")
                    .stringValue(v)
                    .build()));
        }
        SendMessageResponse response = sqsClient.sendMessage(SendMessageRequest.builder()
                .queueUrl(properties.aws().sqs().queueUrl())
                .messageBody(body)
                .messageAttributes(sqsAttrs)
                .build());
        return response.messageId();
    }

    @Override
    public List<QueueMessage> receiveMessages(int maxMessages) {
        List<Message> messages = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(properties.aws().sqs().queueUrl())
                .maxNumberOfMessages(Math.clamp(maxMessages, 1, 10))
                .visibilityTimeout(properties.aws().sqs().visibilityTimeoutSeconds())
                .waitTimeSeconds(1)
                .messageSystemAttributeNames(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT)
                .messageAttributeNames("All")
                .build()).messages();
        return messages.stream().map(this::toQueueMessage).toList();
    }

    @Override
    public void deleteMessage(String receiptHandle) {
        sqsClient.deleteMessage(DeleteMessageRequest.builder()
                .queueUrl(properties.aws().sqs().queueUrl())
                .receiptHandle(receiptHandle)
                .build());
    }

    @Override
    public void failMessage(QueueMessage message, String reason) {
        int backoffSeconds = Math.min(30, Math.max(1, message.receiveCount()) * 5);
        sqsClient.changeMessageVisibility(ChangeMessageVisibilityRequest.builder()
                .queueUrl(properties.aws().sqs().queueUrl())
                .receiptHandle(message.receiptHandle())
                .visibilityTimeout(backoffSeconds)
                .build());
    }

    @Override
    public List<QueueMessage> peekDlqMessages(int maxMessages) {
        List<Message> messages = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(properties.aws().sqs().dlqUrl())
                .maxNumberOfMessages(Math.clamp(maxMessages, 1, 10))
                .visibilityTimeout(0)
                .waitTimeSeconds(0)
                .messageSystemAttributeNames(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT)
                .messageAttributeNames("All")
                .build()).messages();
        return messages.stream().map(this::toQueueMessage).toList();
    }

    @Override
    public int redriveDlq(int maxMessages) {
        int redriven = 0;
        int remaining = Math.clamp(maxMessages, 1, 100);
        while (remaining > 0) {
            List<Message> messages = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                    .queueUrl(properties.aws().sqs().dlqUrl())
                    .maxNumberOfMessages(Math.min(remaining, 10))
                    .visibilityTimeout(30)
                    .waitTimeSeconds(0)
                    .messageAttributeNames("All")
                    .build()).messages();
            if (messages.isEmpty()) {
                break;
            }
            for (Message message : messages) {
                Map<String, String> attrs = new HashMap<>();
                message.messageAttributes().forEach((k, v) -> attrs.put(k, v.stringValue()));
                sendMessage(message.body(), attrs);
                sqsClient.deleteMessage(DeleteMessageRequest.builder()
                        .queueUrl(properties.aws().sqs().dlqUrl())
                        .receiptHandle(message.receiptHandle())
                        .build());
                redriven++;
                remaining--;
            }
        }
        return redriven;
    }

    @Override
    public QueueStats getStats() {
        return new QueueStats(
                approximateCount(properties.aws().sqs().queueUrl()),
                approximateCount(properties.aws().sqs().dlqUrl())
        );
    }

    private int approximateCount(String queueUrl) {
        Map<QueueAttributeName, String> attrs = sqsClient.getQueueAttributes(GetQueueAttributesRequest.builder()
                .queueUrl(queueUrl)
                .attributeNames(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES)
                .build()).attributes();
        return Integer.parseInt(attrs.getOrDefault(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES, "0"));
    }

    private QueueMessage toQueueMessage(Message message) {
        int receiveCount = Integer.parseInt(
                message.attributes().getOrDefault(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, "1")
        );
        Map<String, String> attrs = new HashMap<>();
        message.messageAttributes().forEach((k, v) -> attrs.put(k, v.stringValue()));
        return new QueueMessage(message.messageId(), message.receiptHandle(), message.body(), receiveCount, attrs);
    }
}
