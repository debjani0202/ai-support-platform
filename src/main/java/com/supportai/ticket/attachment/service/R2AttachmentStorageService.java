package com.supportai.ticket.attachment.service;

import com.supportai.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Cloudflare R2 / S3-compatible object storage service for ticket attachments.
 * Activated strictly when 'app.attachments.storage-provider=r2'.
 */
@Service
@ConditionalOnProperty(name = "app.attachments.storage-provider", havingValue = "r2")
public class R2AttachmentStorageService implements AttachmentStorageService {

    private static final Logger log = LoggerFactory.getLogger(R2AttachmentStorageService.class);
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "png", "jpg", "jpeg", "txt");
    private static final Pattern STORAGE_KEY_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.(pdf|png|jpg|jpeg|txt)$"
    );

    private final S3Client s3Client;
    private final String bucket;

    @Autowired
    public R2AttachmentStorageService(
            S3Client s3Client,
            @Value("${app.attachments.r2.bucket:}") String bucket) {
        this.s3Client = Objects.requireNonNull(s3Client, "S3Client must not be null");
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("Cloudflare R2 bucket name must be configured");
        }
        this.bucket = bucket.trim();
    }

    /**
     * Stores an uploaded attachment file into Cloudflare R2 under a generated UUID filename.
     *
     * @return opaque UUID storage key
     */
    @Override
    public String store(MultipartFile file, String validatedExtension) {
        return storeWithUuidGenerator(file, validatedExtension, UUID::randomUUID);
    }

    String storeWithUuidGenerator(
            MultipartFile file,
            String validatedExtension,
            Supplier<UUID> uuidSupplier) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file must not be empty");
        }

        String normalizedExtension = normalizeAndValidateExtension(validatedExtension);
        UUID uuid = Objects.requireNonNull(uuidSupplier.get(), "UUID generator returned null");
        String storageKey = uuid + "." + normalizedExtension;
        validateStorageKeyFormat(storageKey);

        PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(storageKey)
                .contentType(file.getContentType())
                .contentLength(file.getSize())
                .build();

        try (InputStream inputStream = file.getInputStream()) {
            s3Client.putObject(putRequest, RequestBody.fromInputStream(inputStream, file.getSize()));
            return storageKey;
        } catch (IOException ex) {
            log.error("Failed to read attachment upload stream for key {}", storageKey, ex);
            throw new IllegalStateException("Failed to store attachment file", ex);
        } catch (S3Exception ex) {
            log.error("Cloudflare R2 S3 error storing attachment key {}: status={}", storageKey, ex.statusCode(), ex);
            throw new IllegalStateException("Failed to store attachment in remote storage", ex);
        } catch (SdkException ex) {
            log.error("AWS SDK error storing attachment key {}", storageKey, ex);
            throw new IllegalStateException("Failed to store attachment in remote storage", ex);
        }
    }

    /**
     * Loads a stored attachment file from Cloudflare R2 as a Spring Resource.
     */
    @Override
    public Resource loadAsResource(String storageKey) {
        validateStorageKeyFormat(storageKey);

        GetObjectRequest getRequest = GetObjectRequest.builder()
                .bucket(bucket)
                .key(storageKey)
                .build();

        try (ResponseInputStream<GetObjectResponse> responseInputStream = s3Client.getObject(getRequest)) {
            byte[] bytes = responseInputStream.readAllBytes();
            return new ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return storageKey;
                }
            };
        } catch (NoSuchKeyException ex) {
            log.debug("Attachment object key not found in R2: {}", storageKey);
            throw new ResourceNotFoundException("Attachment file not found");
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                log.debug("Attachment object key returned 404 in R2: {}", storageKey);
                throw new ResourceNotFoundException("Attachment file not found");
            }
            log.error("Cloudflare R2 error loading attachment key {}: status={}", storageKey, ex.statusCode(), ex);
            throw new IllegalStateException("Failed to load attachment from remote storage", ex);
        } catch (SdkException | IOException ex) {
            log.error("Failed to load attachment key {} from R2", storageKey, ex);
            throw new IllegalStateException("Failed to load attachment from remote storage", ex);
        }
    }

    /**
     * Deletes a stored attachment file from Cloudflare R2 if present. Missing files are handled idempotently.
     */
    @Override
    public void deleteIfExists(String storageKey) {
        validateStorageKeyFormat(storageKey);

        DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
                .bucket(bucket)
                .key(storageKey)
                .build();

        try {
            s3Client.deleteObject(deleteRequest);
        } catch (NoSuchKeyException ex) {
            log.debug("Attachment object key already absent in R2 during delete: {}", storageKey);
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                log.debug("Attachment object key returned 404 during delete in R2: {}", storageKey);
                return;
            }
            log.error("Cloudflare R2 error deleting attachment key {}: status={}", storageKey, ex.statusCode(), ex);
            throw new IllegalStateException("Failed to delete attachment from remote storage", ex);
        } catch (SdkException ex) {
            log.error("Failed to delete attachment key {} from R2", storageKey, ex);
            throw new IllegalStateException("Failed to delete attachment from remote storage", ex);
        }
    }

    private void validateStorageKeyFormat(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("Storage key must not be blank");
        }
        if (storageKey.indexOf('\0') >= 0
                || storageKey.contains("/")
                || storageKey.contains("\\")
                || storageKey.contains("..")
                || !STORAGE_KEY_PATTERN.matcher(storageKey).matches()) {
            throw new IllegalArgumentException("Invalid attachment storage key format");
        }
    }

    private String normalizeAndValidateExtension(String extension) {
        if (extension == null || extension.isBlank()) {
            throw new IllegalArgumentException("File extension must not be blank");
        }
        String normalized = extension.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(normalized)) {
            throw new IllegalArgumentException("Unsupported file extension: ." + normalized);
        }
        return normalized;
    }
}
