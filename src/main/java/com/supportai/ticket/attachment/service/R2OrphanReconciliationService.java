package com.supportai.ticket.attachment.service;

import com.supportai.ticket.attachment.repository.TicketAttachmentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * Scheduled background reconciliation service that scans Cloudflare R2 object storage
 * and removes confirmed orphaned attachment objects that have no corresponding metadata record in PostgreSQL.
 *
 * Safety Invariant: An R2 object is NEVER deleted unless PostgreSQL affirmatively confirms
 * that no TicketAttachment record exists with that storage key. Any database or network error
 * immediately preserves the object and skips deletion.
 */
@Service
@EnableScheduling
@ConditionalOnProperty(name = "app.attachments.r2.reconciliation.enabled", havingValue = "true")
public class R2OrphanReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(R2OrphanReconciliationService.class);

    private static final Pattern STORAGE_KEY_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.(pdf|png|jpg|jpeg|txt)$"
    );

    private final S3Client s3Client;
    private final TicketAttachmentRepository attachmentRepository;
    private final String bucket;
    private final int gracePeriodHours;
    private final String prefix;
    private final AtomicBoolean isReconciling = new AtomicBoolean(false);

    @Autowired
    public R2OrphanReconciliationService(
            S3Client s3Client,
            TicketAttachmentRepository attachmentRepository,
            @Value("${app.attachments.r2.bucket:}") String bucket,
            @Value("${app.attachments.r2.reconciliation.grace-period-hours:24}") int gracePeriodHours,
            @Value("${app.attachments.r2.reconciliation.prefix:}") String prefix
    ) {
        this.s3Client = Objects.requireNonNull(s3Client, "S3Client must not be null");
        this.attachmentRepository = Objects.requireNonNull(attachmentRepository, "TicketAttachmentRepository must not be null");
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("Cloudflare R2 bucket name must be configured for reconciliation");
        }
        this.bucket = bucket.trim();
        this.gracePeriodHours = Math.max(1, gracePeriodHours);
        this.prefix = (prefix != null) ? prefix.trim() : "";
    }

    /**
     * Scheduled entry point running on the configured cron schedule (default: 03:00 AM daily).
     */
    @Scheduled(cron = "${app.attachments.r2.reconciliation.cron:0 0 3 * * *}")
    public ReconciliationResult scheduledReconcile() {
        return reconcileOrphans();
    }

    /**
     * Executes the reconciliation process using the current system clock.
     */
    public ReconciliationResult reconcileOrphans() {
        return reconcileOrphansAt(Instant.now());
    }

    /**
     * Executes the reconciliation process relative to the provided reference instant.
     * Prevents overlapping executions within the same JVM via an atomic lock.
     */
    public ReconciliationResult reconcileOrphansAt(Instant now) {
        if (!isReconciling.compareAndSet(false, true)) {
            log.warn("[R2Reconciliation] Previous orphan reconciliation run is still in progress. Skipping this execution.");
            return new ReconciliationResult(0, 0, 0, 0, true);
        }

        try {
            return performReconciliation(now);
        } finally {
            isReconciling.set(false);
        }
    }

    private ReconciliationResult performReconciliation(Instant now) {
        Instant cutoffTime = now.minus(Duration.ofHours(gracePeriodHours));
        log.info("[R2Reconciliation] Starting orphan reconciliation for bucket '{}', prefix='{}', gracePeriod={}h, cutoff={}",
                bucket, prefix, gracePeriodHours, cutoffTime);

        int scannedCount = 0;
        int deletedCount = 0;
        int skippedCount = 0;
        int errorCount = 0;

        String continuationToken = null;

        do {
            ListObjectsV2Request.Builder requestBuilder = ListObjectsV2Request.builder()
                    .bucket(bucket)
                    .maxKeys(1000);

            if (!prefix.isEmpty()) {
                requestBuilder.prefix(prefix);
            }
            if (continuationToken != null) {
                requestBuilder.continuationToken(continuationToken);
            }

            ListObjectsV2Response response;
            try {
                response = s3Client.listObjectsV2(requestBuilder.build());
            } catch (Exception ex) {
                log.error("[R2Reconciliation] Failed to list objects from R2 bucket '{}'. Aborting current reconciliation cycle.", bucket, ex);
                errorCount++;
                break;
            }

            for (S3Object s3Object : response.contents()) {
                scannedCount++;
                String fullKey = s3Object.key();

                // 1. Prefix and namespace safety validation
                if (!prefix.isEmpty() && !fullKey.startsWith(prefix)) {
                    log.debug("[R2Reconciliation] Skipping key outside configured prefix: {}", fullKey);
                    skippedCount++;
                    continue;
                }

                String storageKey = fullKey.substring(prefix.length());
                if (storageKey.startsWith("/")) {
                    storageKey = storageKey.substring(1);
                }

                // 2. Reject objects that do not conform to our application's opaque UUID storage key pattern
                if (!STORAGE_KEY_PATTERN.matcher(storageKey).matches()) {
                    log.debug("[R2Reconciliation] Skipping key not matching application storage key pattern: {}", fullKey);
                    skippedCount++;
                    continue;
                }

                // 3. Age protection (ignore objects younger than grace period, skip missing timestamps)
                Instant lastModified = s3Object.lastModified();
                if (lastModified == null) {
                    log.warn("[R2Reconciliation] Skipping key with missing last-modified timestamp: {}", fullKey);
                    skippedCount++;
                    continue;
                }

                if (lastModified.isAfter(cutoffTime)) {
                    log.debug("[R2Reconciliation] Skipping recent key within grace period: key={}, lastModified={}", fullKey, lastModified);
                    skippedCount++;
                    continue;
                }

                // 4. Database existence verification (Strict Safety: DB error -> DO NOT DELETE)
                boolean existsInDb;
                try {
                    existsInDb = attachmentRepository.existsByStoredFilename(storageKey);
                } catch (Exception dbEx) {
                    log.error("[R2Reconciliation] Database lookup failed for key '{}'. Preserving object in storage.", storageKey, dbEx);
                    errorCount++;
                    continue;
                }

                if (existsInDb) {
                    log.debug("[R2Reconciliation] Object is active in PostgreSQL: key={}", storageKey);
                    skippedCount++;
                    continue;
                }

                // 5. Confirmed orphan deletion
                try {
                    s3Client.deleteObject(DeleteObjectRequest.builder()
                            .bucket(bucket)
                            .key(fullKey)
                            .build());
                    log.info("[R2Reconciliation] Deleted confirmed orphan attachment object from R2: key={}", fullKey);
                    deletedCount++;
                } catch (Exception deleteEx) {
                    log.error("[R2Reconciliation] Failed to delete orphan object from R2: key='{}'", fullKey, deleteEx);
                    errorCount++;
                }
            }

            continuationToken = Boolean.TRUE.equals(response.isTruncated()) ? response.nextContinuationToken() : null;
        } while (continuationToken != null);

        log.info("[R2Reconciliation] Completed cycle: scanned={}, deleted={}, skipped={}, errors={}",
                scannedCount, deletedCount, skippedCount, errorCount);

        return new ReconciliationResult(scannedCount, deletedCount, skippedCount, errorCount, false);
    }

    /**
     * Detailed execution result summary.
     */
    public record ReconciliationResult(
            int scannedCount,
            int deletedCount,
            int skippedCount,
            int errorCount,
            boolean lockSkipped
    ) {}
}
