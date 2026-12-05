package com.ledgerpulse.application.port;

public record StorageSettings(
        String inputBucket,
        String outputBucket,
        int presignTtlMinutes
) {
}
