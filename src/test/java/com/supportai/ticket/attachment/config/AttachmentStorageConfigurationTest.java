package com.supportai.ticket.attachment.config;

import com.supportai.ticket.attachment.service.AttachmentStorageService;
import com.supportai.ticket.attachment.service.LocalAttachmentStorageService;
import com.supportai.ticket.attachment.service.R2AttachmentStorageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.services.s3.S3Client;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Isolated Spring configuration tests validating:
 * Storage provider selection (local vs r2) and Spring bean isolation.
 */
class AttachmentStorageConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(
                    AttachmentStorageProperties.class,
                    LocalAttachmentStorageService.class,
                    R2ClientConfig.class,
                    R2AttachmentStorageService.class
            );

    @Test
    @DisplayName("1. When storage-provider property is missing, local storage is selected by default")
    void missingProvider_selectsLocalStorage() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(AttachmentStorageService.class);
            assertThat(context).hasSingleBean(LocalAttachmentStorageService.class);
            assertThat(context).doesNotHaveBean(R2AttachmentStorageService.class);
            assertThat(context).doesNotHaveBean(S3Client.class);
        });
    }

    @Test
    @DisplayName("2. When storage-provider=local, local storage is selected")
    void explicitLocal_selectsLocalStorage() {
        contextRunner
                .withPropertyValues("app.attachments.storage-provider=local")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(AttachmentStorageService.class);
                    assertThat(context).hasSingleBean(LocalAttachmentStorageService.class);
                    assertThat(context).doesNotHaveBean(R2AttachmentStorageService.class);
                    assertThat(context).doesNotHaveBean(S3Client.class);
                });
    }

    @Test
    @DisplayName("3. When storage-provider=r2, R2 storage and S3 client beans are created with test configuration")
    void explicitR2_selectsR2StorageAndS3Client() {
        contextRunner
                .withPropertyValues(
                        "app.attachments.storage-provider=r2",
                        "app.attachments.r2.endpoint=https://test.r2.cloudflarestorage.com",
                        "app.attachments.r2.bucket=test-bucket",
                        "app.attachments.r2.access-key=test-access-key",
                        "app.attachments.r2.secret-key=test-secret-key",
                        "app.attachments.r2.region=auto"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(AttachmentStorageService.class);
                    assertThat(context).hasSingleBean(R2AttachmentStorageService.class);
                    assertThat(context).hasSingleBean(S3Client.class);
                });
    }

    @Test
    @DisplayName("4. When storage-provider=r2, local storage bean is NOT created")
    void r2Provider_doesNotCreateLocalStorageBean() {
        contextRunner
                .withPropertyValues(
                        "app.attachments.storage-provider=r2",
                        "app.attachments.r2.endpoint=https://test.r2.cloudflarestorage.com",
                        "app.attachments.r2.bucket=test-bucket",
                        "app.attachments.r2.access-key=test-access-key",
                        "app.attachments.r2.secret-key=test-secret-key"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(LocalAttachmentStorageService.class);
                });
    }

    @Test
    @DisplayName("5. When storage-provider=local, R2 storage and S3 client beans are NOT created")
    void localProvider_doesNotCreateR2OrS3Beans() {
        contextRunner
                .withPropertyValues("app.attachments.storage-provider=local")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(R2AttachmentStorageService.class);
                    assertThat(context).doesNotHaveBean(S3Client.class);
                });
    }
}
