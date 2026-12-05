package com.ledgerpulse.infrastructure.local;

import com.ledgerpulse.application.port.QueuePort;
import com.ledgerpulse.infrastructure.config.LedgerPulseProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

@Component
@ConditionalOnProperty(name = "ledgerpulse.aws.mode", havingValue = "local-memory")
public class LocalMemoryQueueAdapter implements QueuePort {

    private final LedgerPulseProperties properties;
    private final ConcurrentLinkedQueue<InternalMessage> mainQueue = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<InternalMessage> dlq = new ConcurrentLinkedQueue<>();
    private final ConcurrentHashMap<String, InternalMessage> inflight = new ConcurrentHashMap<>();

    public LocalMemoryQueueAdapter(LedgerPulseProperties properties) {
        this.properties = properties;
    }

    @Override
    public String sendMessage(String body, Map<String, String> attributes) {
        String id = UUID.randomUUID().toString();
        Map<String, String> copy = attributes == null ? new HashMap<>() : new HashMap<>(attributes);
        mainQueue.add(new InternalMessage(id, body, 0, copy));
        return id;
    }

    @Override
    public List<QueueMessage> receiveMessages(int maxMessages) {
        List<QueueMessage> result = new ArrayList<>();
        for (int i = 0; i < maxMessages; i++) {
            InternalMessage msg = mainQueue.poll();
            if (msg == null) {
                break;
            }
            int nextCount = msg.receiveCount() + 1;
            String receipt = UUID.randomUUID().toString();
            InternalMessage updated = new InternalMessage(msg.id(), msg.body(), nextCount, msg.attributes());
            inflight.put(receipt, updated);
            result.add(new QueueMessage(updated.id(), receipt, updated.body(), nextCount, updated.attributes()));
        }
        return result;
    }

    @Override
    public void deleteMessage(String receiptHandle) {
        inflight.remove(receiptHandle);
    }

    @Override
    public void failMessage(QueueMessage message, String reason) {
        InternalMessage current = inflight.remove(message.receiptHandle());
        if (current == null) {
            return;
        }
        Map<String, String> attrs = new HashMap<>(current.attributes());
        if (reason != null && !reason.isBlank()) {
            attrs.put("lastError", reason);
        }
        InternalMessage next = new InternalMessage(current.id(), current.body(), current.receiveCount(), attrs);
        int maxReceive = Math.max(1, properties.aws().sqs().maxReceiveCount());
        if (next.receiveCount() >= maxReceive) {
            dlq.add(next);
        } else {
            mainQueue.add(next);
        }
    }

    @Override
    public List<QueueMessage> peekDlqMessages(int maxMessages) {
        return dlq.stream()
                .limit(maxMessages)
                .map(m -> new QueueMessage(m.id(), m.id(), m.body(), m.receiveCount(), m.attributes()))
                .toList();
    }

    @Override
    public int redriveDlq(int maxMessages) {
        int redriven = 0;
        for (int i = 0; i < maxMessages; i++) {
            InternalMessage msg = dlq.poll();
            if (msg == null) {
                break;
            }
            mainQueue.add(new InternalMessage(msg.id(), msg.body(), 0, msg.attributes()));
            redriven++;
        }
        return redriven;
    }

    @Override
    public QueueStats getStats() {
        return new QueueStats(mainQueue.size() + inflight.size(), dlq.size());
    }

    public void clearAll() {
        mainQueue.clear();
        dlq.clear();
        inflight.clear();
    }

    private record InternalMessage(String id, String body, int receiveCount, Map<String, String> attributes) {
    }
}
