package com.ledgerpulse.application;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Component
public class S3EventParser {

    public record S3ObjectEvent(String bucket, String key, String eventName) {
    }

    private final ObjectMapper objectMapper;

    public S3EventParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<S3ObjectEvent> parse(String messageBody) {
        JsonNode root = objectMapper.readTree(messageBody);
        List<S3ObjectEvent> events = new ArrayList<>();

        if (root.has("Event") && "s3:TestEvent".equals(root.path("Event").asString())) {
            return events;
        }

        JsonNode records = root.path("Records");
        if (records.isArray()) {
            for (JsonNode record : records) {
                JsonNode s3 = record.path("s3");
                String bucket = s3.path("bucket").path("name").asString("");
                String rawKey = s3.path("object").path("key").asString("");
                String eventName = record.path("eventName").asString("ObjectCreated:Put");
                if (!bucket.isBlank() && !rawKey.isBlank()) {
                    String decodedKey = URLDecoder.decode(rawKey, StandardCharsets.UTF_8);
                    events.add(new S3ObjectEvent(bucket, decodedKey, eventName));
                }
            }
            return events;
        }

        if (root.has("bucket") && root.has("s3Key")) {
            events.add(new S3ObjectEvent(
                    root.path("bucket").asString(),
                    root.path("s3Key").asString(),
                    "ManualTrigger"
            ));
        }
        return events;
    }
}
