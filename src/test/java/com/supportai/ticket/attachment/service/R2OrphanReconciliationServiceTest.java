package com.supportai.ticket.attachment.service;

import com.supportai.ticket.attachment.config.AttachmentStorageProperties;
import com.supportai.ticket.attachment.config.R2ClientConfig;
import com.supportai.ticket.attachment.repository.TicketAttachmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class R2OrphanReconciliationServiceTest {

    @Mock
    private S3Client s3Client;

    @Mock
    private TicketAttachmentRepository attachmentRepository;

    private static final String BUCKET = "test-support-bucket";
    private static final int GRACE_PERIOD_HOURS = 24;
    private static final String PREFIX = "";

    private R2OrphanReconciliationService reconciliationService;
    private Instant testNow;

    @BeforeEach
    void setUp() {
        testNow = Instant.parse("2026-11-21T03:00:00Z");
        reconciliationService = new R2OrphanReconciliationService(
                s3Client,
                attachmentRepository,
                BUCKET,
                GRACE_PERIOD_HOURS,
                PREFIX
        );
    }

    @Test
    @DisplayName("1. Recent object is retained (younger than 24h grace period)")
    void recentObject_isRetained() {
        String key = UUID.randomUUID() + ".pdf";
        Instant recentTime = testNow.minus(Duration.ofHours(2)); // Only 2h old

        S3Object recentObject = S3Object.builder().key(key).lastModified(recentTime).build();
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder().contents(List.of(recentObject)).isTruncated(false).build());

        var result = reconciliationService.reconcileOrphansAt(testNow);

        assertEquals(1, result.scannedCount());
        assertEquals(0, result.deletedCount());
        assertEquals(1, result.skippedCount());
        assertEquals(0, result.errorCount());

        verify(attachmentRepository, never()).existsByStoredFilename(any());
        verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("2. Old object with matching database metadata is retained")
    void oldObjectWithMatchingMetadata_isRetained() {
        String key = UUID.randomUUID() + ".png";
        Instant oldTime = testNow.minus(Duration.ofHours(48)); // 48h old

        S3Object oldObject = S3Object.builder().key(key).lastModified(oldTime).build();
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder().contents(List.of(oldObject)).isTruncated(false).build());
        when(attachmentRepository.existsByStoredFilename(key)).thenReturn(true);

        var result = reconciliationService.reconcileOrphansAt(testNow);

        assertEquals(1, result.scannedCount());
        assertEquals(0, result.deletedCount());
        assertEquals(1, result.skippedCount());
        assertEquals(0, result.errorCount());

        verify(attachmentRepository).existsByStoredFilename(key);
        verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("3. Old object with no matching database metadata is deleted")
    void oldObjectWithoutMetadata_isDeleted() {
        String key = UUID.randomUUID() + ".txt";
        Instant oldTime = testNow.minus(Duration.ofHours(36)); // 36h old

        S3Object orphanObject = S3Object.builder().key(key).lastModified(oldTime).build();
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder().contents(List.of(orphanObject)).isTruncated(false).build());
        when(attachmentRepository.existsByStoredFilename(key)).thenReturn(false);
        when(s3Client.deleteObject(any(DeleteObjectRequest.class))).thenReturn(DeleteObjectResponse.builder().build());

        var result = reconciliationService.reconcileOrphansAt(testNow);

        assertEquals(1, result.scannedCount());
        assertEquals(1, result.deletedCount());
        assertEquals(0, result.skippedCount());
        assertEquals(0, result.errorCount());

        ArgumentCaptor<DeleteObjectRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(deleteCaptor.capture());
        assertEquals(BUCKET, deleteCaptor.getValue().bucket());
        assertEquals(key, deleteCaptor.getValue().key());
    }

    @Test
    @DisplayName("4. Database lookup exception prevents deletion (safety invariant)")
    void databaseLookupException_preventsDeletion() {
        String key = UUID.randomUUID() + ".pdf";
        Instant oldTime = testNow.minus(Duration.ofHours(50));

        S3Object oldObject = S3Object.builder().key(key).lastModified(oldTime).build();
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder().contents(List.of(oldObject)).isTruncated(false).build());
        when(attachmentRepository.existsByStoredFilename(key))
                .thenThrow(new RuntimeException("PostgreSQL connection timeout"));

        var result = reconciliationService.reconcileOrphansAt(testNow);

        assertEquals(1, result.scannedCount());
        assertEquals(0, result.deletedCount());
        assertEquals(0, result.skippedCount());
        assertEquals(1, result.errorCount());

        // CRITICAL SAFETY ASSERTION: Object was NOT deleted
        verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("5. R2 listing exception is handled safely")
    void r2ListingException_isHandledSafely() {
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenThrow(S3Exception.builder().statusCode(503).message("Service Unavailable").build());

        var result = reconciliationService.reconcileOrphansAt(testNow);

        assertEquals(0, result.scannedCount());
        assertEquals(0, result.deletedCount());
        assertEquals(0, result.skippedCount());
        assertEquals(1, result.errorCount());

        verify(attachmentRepository, never()).existsByStoredFilename(any());
        verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("6. Multi-page listing processes continuation tokens across pages")
    void multiPageListing_processesContinuationTokens() {
        String keyPage1 = UUID.randomUUID() + ".pdf";
        String keyPage2 = UUID.randomUUID() + ".jpg";
        Instant oldTime = testNow.minus(Duration.ofHours(30));

        S3Object obj1 = S3Object.builder().key(keyPage1).lastModified(oldTime).build();
        S3Object obj2 = S3Object.builder().key(keyPage2).lastModified(oldTime).build();

        ListObjectsV2Response page1 = ListObjectsV2Response.builder()
                .contents(List.of(obj1))
                .isTruncated(true)
                .nextContinuationToken("token-2")
                .build();

        ListObjectsV2Response page2 = ListObjectsV2Response.builder()
                .contents(List.of(obj2))
                .isTruncated(false)
                .build();

        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(page1)
                .thenReturn(page2);

        when(attachmentRepository.existsByStoredFilename(keyPage1)).thenReturn(false);
        when(attachmentRepository.existsByStoredFilename(keyPage2)).thenReturn(false);
        when(s3Client.deleteObject(any(DeleteObjectRequest.class))).thenReturn(DeleteObjectResponse.builder().build());

        var result = reconciliationService.reconcileOrphansAt(testNow);

        assertEquals(2, result.scannedCount());
        assertEquals(2, result.deletedCount());
        assertEquals(0, result.skippedCount());
        assertEquals(0, result.errorCount());

        verify(s3Client, times(2)).listObjectsV2(any(ListObjectsV2Request.class));
        verify(s3Client, times(2)).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("7. Object outside the dedicated prefix or not matching storage pattern is never deleted")
    void foreignOrUnrelatedObject_isNeverDeleted() {
        R2OrphanReconciliationService prefixedService = new R2OrphanReconciliationService(
                s3Client,
                attachmentRepository,
                BUCKET,
                GRACE_PERIOD_HOURS,
                "attachments/"
        );

        Instant oldTime = testNow.minus(Duration.ofHours(100));
        S3Object foreignObject = S3Object.builder().key("backups/db.dump").lastModified(oldTime).build();
        S3Object nonUuidObject = S3Object.builder().key("attachments/manual-upload.png").lastModified(oldTime).build();

        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder().contents(List.of(foreignObject, nonUuidObject)).isTruncated(false).build());

        var result = prefixedService.reconcileOrphansAt(testNow);

        assertEquals(2, result.scannedCount());
        assertEquals(0, result.deletedCount());
        assertEquals(2, result.skippedCount());
        assertEquals(0, result.errorCount());

        verify(attachmentRepository, never()).existsByStoredFilename(any());
        verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("8. Missing last-modified timestamp is skipped safely")
    void missingLastModified_isSkipped() {
        String key = UUID.randomUUID() + ".txt";
        S3Object objectWithoutTimestamp = S3Object.builder().key(key).lastModified(null).build();

        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder().contents(List.of(objectWithoutTimestamp)).isTruncated(false).build());

        var result = reconciliationService.reconcileOrphansAt(testNow);

        assertEquals(1, result.scannedCount());
        assertEquals(0, result.deletedCount());
        assertEquals(1, result.skippedCount());
        assertEquals(0, result.errorCount());

        verify(attachmentRepository, never()).existsByStoredFilename(any());
        verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("9 & 10. Disabled reconciliation or local storage excludes reconciliation service bean")
    void disabledReconciliation_excludesBeanFromContext() {
        ApplicationContextRunner contextRunner = new ApplicationContextRunner()
                .withUserConfiguration(
                        AttachmentStorageProperties.class,
                        LocalAttachmentStorageService.class,
                        R2ClientConfig.class,
                        R2AttachmentStorageService.class,
                        R2OrphanReconciliationService.class
                );

        // When reconciliation is disabled (default in local development)
        contextRunner
                .withPropertyValues(
                        "app.attachments.storage-provider=local",
                        "app.attachments.r2.reconciliation.enabled=false"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(R2OrphanReconciliationService.class);
                });

        // When storage-provider is r2 but reconciliation is explicitly false
        contextRunner
                .withPropertyValues(
                        "app.attachments.storage-provider=r2",
                        "app.attachments.r2.endpoint=https://test.r2.cloudflarestorage.com",
                        "app.attachments.r2.bucket=test-bucket",
                        "app.attachments.r2.access-key=test-access-key",
                        "app.attachments.r2.secret-key=test-secret-key",
                        "app.attachments.r2.reconciliation.enabled=false"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(R2OrphanReconciliationService.class);
                });
    }

    @Test
    @DisplayName("11. Concurrent execution within same JVM is skipped via atomic lock")
    void concurrentExecution_isSkippedViaAtomicLock() throws Exception {
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch blockLatch = new CountDownLatch(1);

        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class))).thenAnswer(invocation -> {
            startLatch.countDown();
            blockLatch.await(5, TimeUnit.SECONDS);
            return ListObjectsV2Response.builder().contents(List.of()).isTruncated(false).build();
        });

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<R2OrphanReconciliationService.ReconciliationResult> firstTask =
                    executor.submit(() -> reconciliationService.reconcileOrphansAt(testNow));

            assertTrue(startLatch.await(3, TimeUnit.SECONDS));

            // Second execution attempt while first is blocked
            var secondResult = reconciliationService.reconcileOrphansAt(testNow);
            assertTrue(secondResult.lockSkipped(), "Second overlapping execution must be skipped via lock");

            blockLatch.countDown();
            var firstResult = firstTask.get(5, TimeUnit.SECONDS);
            assertFalse(firstResult.lockSkipped(), "First execution must complete normally");
        } finally {
            blockLatch.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("12. Deletion failure on one object does not abort subsequent objects in batch")
    void deletionFailure_doesNotAbortSubsequentObjects() {
        String key1 = UUID.randomUUID() + ".pdf";
        String key2 = UUID.randomUUID() + ".png";
        Instant oldTime = testNow.minus(Duration.ofHours(30));

        S3Object obj1 = S3Object.builder().key(key1).lastModified(oldTime).build();
        S3Object obj2 = S3Object.builder().key(key2).lastModified(oldTime).build();

        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder().contents(List.of(obj1, obj2)).isTruncated(false).build());
        when(attachmentRepository.existsByStoredFilename(key1)).thenReturn(false);
        when(attachmentRepository.existsByStoredFilename(key2)).thenReturn(false);

        // First delete throws error, second delete succeeds
        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(500).message("Network glitch").build())
                .thenReturn(DeleteObjectResponse.builder().build());

        var result = reconciliationService.reconcileOrphansAt(testNow);

        assertEquals(2, result.scannedCount());
        assertEquals(1, result.deletedCount());
        assertEquals(0, result.skippedCount());
        assertEquals(1, result.errorCount());

        verify(s3Client, times(2)).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("13 & 14. Constructor validates non-blank bucket and non-null dependencies")
    void constructorValidation_rejectsInvalidConfig() {
        assertThrows(IllegalStateException.class, () ->
                new R2OrphanReconciliationService(s3Client, attachmentRepository, "", 24, ""));
        assertThrows(NullPointerException.class, () ->
                new R2OrphanReconciliationService(null, attachmentRepository, BUCKET, 24, ""));
        assertThrows(NullPointerException.class, () ->
                new R2OrphanReconciliationService(s3Client, null, BUCKET, 24, ""));
    }
}
