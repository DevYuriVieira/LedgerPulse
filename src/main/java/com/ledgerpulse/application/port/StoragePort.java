package com.ledgerpulse.application.port;

import java.io.InputStream;
import java.time.Duration;

public interface StoragePort {

    String createPresignedPutUrl(String bucket, String key, String contentType, Duration ttl);

    String createPresignedGetUrl(String bucket, String key, Duration ttl);

    void putObject(String bucket, String key, byte[] content, String contentType);

    InputStream getObjectStream(String bucket, String key);

    boolean exists(String bucket, String key);
}
