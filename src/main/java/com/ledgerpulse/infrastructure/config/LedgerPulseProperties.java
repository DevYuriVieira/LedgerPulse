package com.ledgerpulse.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ledgerpulse")
public record LedgerPulseProperties(
        Aws aws,
        Security security,
        Demo demo
) {

    public record Aws(
            String mode,
            String region,
            String endpoint,
            String accessKey,
            String secretKey,
            S3 s3,
            Sqs sqs
    ) {
    }

    public record S3(
            String inputBucket,
            String outputBucket,
            int presignTtlMinutes
    ) {
    }

    public record Sqs(
            String queueUrl,
            String dlqUrl,
            boolean pollEnabled,
            long pollDelayMs,
            int maxMessagesPerPoll,
            int visibilityTimeoutSeconds,
            int maxReceiveCount
    ) {
    }

    public record Security(
            String apiKey,
            int rateLimitPerMinute
    ) {
    }

    public record Demo(
            boolean enabled
    ) {
    }
}
