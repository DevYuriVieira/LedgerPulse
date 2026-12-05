package com.ledgerpulse.infrastructure.local;

import com.ledgerpulse.application.port.QueuePort;
import com.ledgerpulse.application.port.StoragePort;
import com.ledgerpulse.domain.exception.ResourceNotFoundException;
import com.ledgerpulse.infrastructure.config.LedgerPulseProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "ledgerpulse.aws.mode", havingValue = "local-memory")
public class LocalMemoryStorageAdapter implements StoragePort {

    private final LedgerPulseProperties properties;
    private final QueuePort queuePort;
    private final Clock clock;
    private final ConcurrentHashMap<String, StoredObject> objects = new ConcurrentHashMap<>();

    public record StoredObject(byte[] content, String contentType) {
    }

    public LocalMemoryStorageAdapter(LedgerPulseProperties properties, QueuePort queuePort, Clock clock) {
        this.properties = properties;
        this.queuePort = queuePort;
        this.clock = clock;
    }

    @Override
    public String createPresignedPutUrl(String bucket, String key, String contentType, Duration ttl) {
        return "/api/v1/local-storage/objects?bucket=" + URLEncoder.encode(bucket, StandardCharsets.UTF_8)
                + "&key=" + URLEncoder.encode(key, StandardCharsets.UTF_8);
    }

    @Override
    public String createPresignedGetUrl(String bucket, String key, Duration ttl) {
        return "/api/v1/local-storage/objects?bucket=" + URLEncoder.encode(bucket, StandardCharsets.UTF_8)
                + "&key=" + URLEncoder.encode(key, StandardCharsets.UTF_8);
    }

    @Override
    public void putObject(String bucket, String key, byte[] content, String contentType) {
        objects.put(compositeKey(bucket, key), new StoredObject(content, contentType));
        if (bucket.equals(properties.aws().s3().inputBucket())) {
            emitS3ObjectCreatedEvent(bucket, key, content.length);
        }
    }

    @Override
    public InputStream getObjectStream(String bucket, String key) {
        StoredObject stored = objects.get(compositeKey(bucket, key));
        if (stored == null) {
            throw new ResourceNotFoundException("Object not found in local storage: " + bucket + "/" + key);
        }
        return new ByteArrayInputStream(stored.content());
    }

    @Override
    public boolean exists(String bucket, String key) {
        return objects.containsKey(compositeKey(bucket, key));
    }

    public StoredObject getStoredObject(String bucket, String key) {
        StoredObject stored = objects.get(compositeKey(bucket, key));
        if (stored == null) {
            throw new ResourceNotFoundException("Object not found in local storage: " + bucket + "/" + key);
        }
        return stored;
    }

    private void emitS3ObjectCreatedEvent(String bucket, String key, int size) {
        String encodedKey = URLEncoder.encode(key, StandardCharsets.UTF_8).replace("%2F", "/");
        String eventJson = """
                {
                  "Records": [
                    {
                      "eventVersion": "2.1",
                      "eventSource": "aws:s3",
                      "awsRegion": "%s",
                      "eventTime": "%s",
                      "eventName": "ObjectCreated:Put",
                      "s3": {
                        "bucket": { "name": "%s" },
                        "object": { "key": "%s", "size": %d }
                      }
                    }
                  ]
                }
                """.formatted(properties.aws().region(), clock.instant().toString(), bucket, encodedKey, size);
        queuePort.sendMessage(eventJson, Map.of("source", "aws:s3"));
    }

    private String compositeKey(String bucket, String key) {
        return bucket + "::" + key;
    }
}
