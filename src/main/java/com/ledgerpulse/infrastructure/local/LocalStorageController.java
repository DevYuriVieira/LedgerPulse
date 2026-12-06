package com.ledgerpulse.infrastructure.local;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Hidden
@RestController
@RequestMapping("/api/v1/local-storage")
@ConditionalOnProperty(name = "ledgerpulse.aws.mode", havingValue = "local-memory")
public class LocalStorageController {

    private final LocalMemoryStorageAdapter storageAdapter;

    public LocalStorageController(LocalMemoryStorageAdapter storageAdapter) {
        this.storageAdapter = storageAdapter;
    }

    @PutMapping("/objects")
    public ResponseEntity<Void> upload(
            @RequestParam String bucket,
            @RequestParam String key,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, defaultValue = "text/csv") String contentType,
            @RequestBody byte[] payload
    ) {
        storageAdapter.putObject(bucket, key, payload, contentType);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/objects")
    public ResponseEntity<byte[]> download(
            @RequestParam String bucket,
            @RequestParam String key
    ) {
        LocalMemoryStorageAdapter.StoredObject stored = storageAdapter.getStoredObject(bucket, key);
        String rawFileName = key.contains("/") ? key.substring(key.lastIndexOf('/') + 1) : key;
        String safeFileName = rawFileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safeFileName.isBlank()) {
            safeFileName = "download";
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + safeFileName + "\"")
                .contentType(MediaType.parseMediaType(stored.contentType()))
                .body(stored.content());
    }
}
