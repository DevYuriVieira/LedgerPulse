package com.ledgerpulse.application;

import com.ledgerpulse.application.port.MetricsPort;
import com.ledgerpulse.application.port.QueuePort;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class DlqOperationsService {

    private final QueuePort queuePort;
    private final MetricsPort metrics;

    public DlqOperationsService(QueuePort queuePort, MetricsPort metrics) {
        this.queuePort = queuePort;
        this.metrics = metrics;
    }

    public QueuePort.QueueStats getQueueStats() {
        return queuePort.getStats();
    }

    public List<QueuePort.QueueMessage> peekDlq(int maxMessages) {
        validateMaxMessages(maxMessages);
        return queuePort.peekDlqMessages(maxMessages);
    }

    public int redriveDlq(int maxMessages) {
        validateMaxMessages(maxMessages);
        int count = queuePort.redriveDlq(maxMessages);
        if (count > 0) {
            metrics.incrementDlqRedriven(count);
        }
        return count;
    }

    private void validateMaxMessages(int maxMessages) {
        if (maxMessages < 1 || maxMessages > 100) {
            throw new IllegalArgumentException("maxMessages must be between 1 and 100");
        }
    }
}
