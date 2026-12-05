package com.ledgerpulse.infrastructure.config;

import com.ledgerpulse.application.port.StorageSettings;
import com.ledgerpulse.domain.engine.CsvStatementParser;
import com.ledgerpulse.domain.engine.ReconciliationEngine;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ApplicationConfig {

    @Bean
    public Clock systemClock() {
        return Clock.systemUTC();
    }

    @Bean
    public CsvStatementParser csvStatementParser() {
        return new CsvStatementParser();
    }

    @Bean
    public ReconciliationEngine reconciliationEngine(CsvStatementParser csvStatementParser) {
        return new ReconciliationEngine(csvStatementParser);
    }

    @Bean
    public StorageSettings storageSettings(LedgerPulseProperties properties) {
        LedgerPulseProperties.S3 s3 = properties.aws().s3();
        return new StorageSettings(s3.inputBucket(), s3.outputBucket(), s3.presignTtlMinutes());
    }

    @Bean
    public OpenAPI ledgerPulseOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("LedgerPulse API")
                        .version("1.0.0")
                        .description("Cloud-native asynchronous financial reconciliation engine powered by Spring Boot 4.2.0, Java 21 Virtual Threads, S3 Event Notifications, SQS/DLQ, and OpenTelemetry."));
    }
}
