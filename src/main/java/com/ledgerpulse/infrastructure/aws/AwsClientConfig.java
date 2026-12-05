package com.ledgerpulse.infrastructure.aws;

import com.ledgerpulse.infrastructure.config.LedgerPulseProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.SqsClientBuilder;

import java.net.URI;

@Configuration
@ConditionalOnProperty(name = "ledgerpulse.aws.mode", havingValue = "aws", matchIfMissing = true)
public class AwsClientConfig {

    @Bean
    public S3Client s3Client(LedgerPulseProperties properties) {
        LedgerPulseProperties.Aws aws = properties.aws();
        S3ClientBuilder builder = S3Client.builder()
                .region(Region.of(aws.region()))
                .credentialsProvider(credentialsProvider(aws))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(hasCustomEndpoint(aws))
                        .build());
        if (hasCustomEndpoint(aws)) {
            builder.endpointOverride(URI.create(aws.endpoint()));
        }
        return builder.build();
    }

    @Bean
    public S3Presigner s3Presigner(LedgerPulseProperties properties) {
        LedgerPulseProperties.Aws aws = properties.aws();
        S3Presigner.Builder builder = S3Presigner.builder()
                .region(Region.of(aws.region()))
                .credentialsProvider(credentialsProvider(aws))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(hasCustomEndpoint(aws))
                        .build());
        if (hasCustomEndpoint(aws)) {
            builder.endpointOverride(URI.create(aws.endpoint()));
        }
        return builder.build();
    }

    @Bean
    public SqsClient sqsClient(LedgerPulseProperties properties) {
        LedgerPulseProperties.Aws aws = properties.aws();
        SqsClientBuilder builder = SqsClient.builder()
                .region(Region.of(aws.region()))
                .credentialsProvider(credentialsProvider(aws));
        if (hasCustomEndpoint(aws)) {
            builder.endpointOverride(URI.create(aws.endpoint()));
        }
        return builder.build();
    }

    private boolean hasCustomEndpoint(LedgerPulseProperties.Aws aws) {
        return aws.endpoint() != null && !aws.endpoint().isBlank();
    }

    private AwsCredentialsProvider credentialsProvider(LedgerPulseProperties.Aws aws) {
        if (aws.accessKey() != null && !aws.accessKey().isBlank()
                && aws.secretKey() != null && !aws.secretKey().isBlank()) {
            return StaticCredentialsProvider.create(AwsBasicCredentials.create(aws.accessKey(), aws.secretKey()));
        }
        return DefaultCredentialsProvider.create();
    }
}
