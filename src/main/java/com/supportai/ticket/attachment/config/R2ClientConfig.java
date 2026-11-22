package com.supportai.ticket.attachment.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

import java.net.URI;

/**
 * Spring configuration creating the AWS SDK S3 client tuned for Cloudflare R2 compatibility.
 * Activated strictly when the storage provider is configured as 'r2'.
 */
@Configuration
@ConditionalOnProperty(name = "app.attachments.storage-provider", havingValue = "r2")
public class R2ClientConfig {

    @Value("${app.attachments.r2.endpoint:}")
    private String endpoint;

    @Value("${app.attachments.r2.access-key:}")
    private String accessKey;

    @Value("${app.attachments.r2.secret-key:}")
    private String secretKey;

    @Value("${app.attachments.r2.region:auto}")
    private String region;

    @Bean(destroyMethod = "close")
    public S3Client r2S3Client() {
        if (endpoint == null || endpoint.isBlank()) {
            throw new IllegalStateException("Cloudflare R2 endpoint must be configured when storage-provider is r2");
        }
        if (accessKey == null || accessKey.isBlank()) {
            throw new IllegalStateException("Cloudflare R2 access-key must be configured when storage-provider is r2");
        }
        if (secretKey == null || secretKey.isBlank()) {
            throw new IllegalStateException("Cloudflare R2 secret-key must be configured when storage-provider is r2");
        }

        S3Configuration s3Configuration = S3Configuration.builder()
                .pathStyleAccessEnabled(true)
                .chunkedEncodingEnabled(false)
                .build();

        String effectiveRegion = (region == null || region.isBlank()) ? "auto" : region.trim();

        return S3Client.builder()
                .endpointOverride(URI.create(endpoint.trim()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey.trim(), secretKey.trim())
                ))
                .region(Region.of(effectiveRegion))
                .serviceConfiguration(s3Configuration)
                .build();
    }
}
