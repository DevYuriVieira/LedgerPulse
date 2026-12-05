package com.ledgerpulse.application;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class S3EventParserTest {

    private final S3EventParser parser = new S3EventParser(new ObjectMapper());

    @Test
    void parsesNativeS3ObjectCreatedNotificationWithUrlDecoding() {
        String s3Event = """
                {
                  "Records": [
                    {
                      "eventSource": "aws:s3",
                      "eventName": "ObjectCreated:Put",
                      "s3": {
                        "bucket": { "name": "ledgerpulse-statements-in" },
                        "object": { "key": "tenants/acme/batches/123/bank+statement+dec.csv" }
                      }
                    }
                  ]
                }
                """;

        List<S3EventParser.S3ObjectEvent> events = parser.parse(s3Event);

        assertThat(events).hasSize(1);
        assertThat(events.get(0).bucket()).isEqualTo("ledgerpulse-statements-in");
        assertThat(events.get(0).key()).isEqualTo("tenants/acme/batches/123/bank statement dec.csv");
    }

    @Test
    void parsesManualTriggerPayload() {
        String payload = """
                {
                  "bucket": "ledgerpulse-statements-in",
                  "s3Key": "tenants/acme/batches/999/manual.csv"
                }
                """;

        List<S3EventParser.S3ObjectEvent> events = parser.parse(payload);

        assertThat(events).containsExactly(
                new S3EventParser.S3ObjectEvent("ledgerpulse-statements-in", "tenants/acme/batches/999/manual.csv", "ManualTrigger")
        );
    }

    @Test
    void ignoresS3TestEvent() {
        String testEvent = """
                {
                  "Service": "Amazon S3",
                  "Event": "s3:TestEvent",
                  "Bucket": "ledgerpulse-statements-in"
                }
                """;

        assertThat(parser.parse(testEvent)).isEmpty();
    }
}
