package com.ledgerpulse.infrastructure.aws;

import com.ledgerpulse.application.ReconciliationService;
import com.ledgerpulse.domain.enums.BatchStatus;
import com.ledgerpulse.domain.model.ReconciliationBatch;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.Event;
import software.amazon.awssdk.services.s3.model.NotificationConfiguration;
import software.amazon.awssdk.services.s3.model.PutBucketNotificationConfigurationRequest;
import software.amazon.awssdk.services.s3.model.QueueConfiguration;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "ledgerpulse.aws.sqs.poll-enabled=false",
        "management.tracing.export.enabled=false",
        "management.otlp.metrics.export.enabled=false"
})
class AwsCloudIntegrationTest {

    private static final String INPUT_BUCKET = "ledgerpulse-it-in";
    private static final String OUTPUT_BUCKET = "ledgerpulse-it-out";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("ledgerpulse")
            .withUsername("ledgerpulse")
            .withPassword("ledgerpulse");

    @Container
    static final LocalStackContainer LOCALSTACK = new LocalStackContainer(
            DockerImageName.parse("localstack/localstack:4.0")
    ).withServices(LocalStackContainer.Service.S3, LocalStackContainer.Service.SQS);

    private static String mainQueueUrl;
    private static String dlqUrl;

    private static synchronized void ensureCloudResourcesInitialized() {
        if (mainQueueUrl != null) {
            return;
        }
        StaticCredentialsProvider creds = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(LOCALSTACK.getAccessKey(), LOCALSTACK.getSecretKey())
        );
        Region region = Region.of(LOCALSTACK.getRegion());

        try (S3Client s3 = S3Client.builder()
                .endpointOverride(LOCALSTACK.getEndpoint())
                .region(region)
                .credentialsProvider(creds)
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
             SqsClient sqs = SqsClient.builder()
                     .endpointOverride(LOCALSTACK.getEndpoint())
                     .region(region)
                     .credentialsProvider(creds)
                     .build()) {

            s3.createBucket(b -> b.bucket(INPUT_BUCKET));
            s3.createBucket(b -> b.bucket(OUTPUT_BUCKET));

            dlqUrl = sqs.createQueue(q -> q.queueName("ledgerpulse-it-dlq")).queueUrl();
            String dlqArn = sqs.getQueueAttributes(GetQueueAttributesRequest.builder()
                    .queueUrl(dlqUrl)
                    .attributeNames(QueueAttributeName.QUEUE_ARN)
                    .build()).attributes().get(QueueAttributeName.QUEUE_ARN);

            mainQueueUrl = sqs.createQueue(q -> q.queueName("ledgerpulse-it-main")
                    .attributes(Map.of(
                            QueueAttributeName.REDRIVE_POLICY,
                            "{\"deadLetterTargetArn\":\"" + dlqArn + "\",\"maxReceiveCount\":\"3\"}"
                    ))).queueUrl();

            String mainArn = sqs.getQueueAttributes(GetQueueAttributesRequest.builder()
                    .queueUrl(mainQueueUrl)
                    .attributeNames(QueueAttributeName.QUEUE_ARN)
                    .build()).attributes().get(QueueAttributeName.QUEUE_ARN);

            s3.putBucketNotificationConfiguration(PutBucketNotificationConfigurationRequest.builder()
                    .bucket(INPUT_BUCKET)
                    .notificationConfiguration(NotificationConfiguration.builder()
                            .queueConfigurations(QueueConfiguration.builder()
                                    .queueArn(mainArn)
                                    .events(Event.S3_OBJECT_CREATED)
                                    .build())
                            .build())
                    .build());
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        ensureCloudResourcesInitialized();
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("ledgerpulse.aws.mode", () -> "aws");
        registry.add("ledgerpulse.aws.region", LOCALSTACK::getRegion);
        registry.add("ledgerpulse.aws.endpoint", () -> LOCALSTACK.getEndpoint().toString());
        registry.add("ledgerpulse.aws.access-key", LOCALSTACK::getAccessKey);
        registry.add("ledgerpulse.aws.secret-key", LOCALSTACK::getSecretKey);
        registry.add("ledgerpulse.aws.s3.input-bucket", () -> INPUT_BUCKET);
        registry.add("ledgerpulse.aws.s3.output-bucket", () -> OUTPUT_BUCKET);
        registry.add("ledgerpulse.aws.sqs.queue-url", () -> mainQueueUrl);
        registry.add("ledgerpulse.aws.sqs.dlq-url", () -> dlqUrl);
    }

    @Autowired
    private ReconciliationService reconciliationService;

    @Autowired
    private SqsReconciliationWorker worker;

    @Autowired
    private AwsSqsQueueAdapter queueAdapter;

    @Test
    void uploadsViaRealS3PresignedUrlTriggersSqsAndGeneratesPresignedPdfOnPostgres16() throws Exception {
        ReconciliationService.PresignResult presign = reconciliationService.createPresignedBatch(
                "cloud-tenant",
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 4),
                "statement.csv"
        );

        String csv = """
                external_reference,amount_cents,currency,entry_date
                TXN-AWS-1,99000,BRL,2026-12-02
                """;

        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        HttpResponse<String> uploadRes = http.send(
                HttpRequest.newBuilder(URI.create(presign.uploadUrl()))
                        .header("Content-Type", "text/csv")
                        .PUT(HttpRequest.BodyPublishers.ofString(csv, StandardCharsets.UTF_8))
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );
        assertThat(uploadRes.statusCode()).isEqualTo(200);

        for (int attempt = 0; attempt < 8; attempt++) {
            var messages = queueAdapter.receiveMessages(5);
            for (var msg : messages) {
                worker.processMessage(msg);
            }
            ReconciliationBatch current = reconciliationService.getBatch(presign.batchId());
            if (current.getStatus() == BatchStatus.COMPLETED) {
                break;
            }
            Thread.sleep(300);
        }

        ReconciliationBatch batch = reconciliationService.getBatch(presign.batchId());
        assertThat(batch.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(batch.getReportPdfSha256()).hasSize(64);

        ReconciliationService.ReportLinks links = reconciliationService.getReportLinks(presign.batchId());
        HttpResponse<byte[]> pdfRes = http.send(
                HttpRequest.newBuilder(URI.create(links.pdfUrl())).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray()
        );
        assertThat(pdfRes.statusCode()).isEqualTo(200);
        assertThat(new String(pdfRes.body(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }
}
