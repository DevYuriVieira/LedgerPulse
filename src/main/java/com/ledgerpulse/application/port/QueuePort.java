package com.ledgerpulse.application.port;

import java.util.List;
import java.util.Map;

public interface QueuePort {

    record QueueMessage(
            String messageId,
            String receiptHandle,
            String body,
            int receiveCount,
            Map<String, String> attributes
    ) {
    }

    record QueueStats(int approximateMessages, int approximateDlqMessages) {
    }

    String sendMessage(String body, Map<String, String> attributes);

    List<QueueMessage> receiveMessages(int maxMessages);

    void deleteMessage(String receiptHandle);

    void failMessage(QueueMessage message, String reason);

    List<QueueMessage> peekDlqMessages(int maxMessages);

    int redriveDlq(int maxMessages);

    QueueStats getStats();
}
