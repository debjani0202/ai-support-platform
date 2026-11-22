package com.supportai.ticket.attachment.service;

import com.supportai.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class R2AttachmentStorageServiceTest {

    @Mock
    private S3Client s3Client;

    private static final String BUCKET = "support-attachments-bucket";
    private R2AttachmentStorageService storageService;

    @BeforeEach
    void setUp() {
        storageService = new R2AttachmentStorageService(s3Client, BUCKET);
    }

    @Test
    void store_successfulUpload_storesWithCorrectBucketAndObjectKey_andNoOriginalFilenameLeakage() {
        byte[] content = "%PDF-1.7\nSample PDF payload".getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile file = new MockMultipartFile(
                "file", "sensitive-personal-document.pdf", "application/pdf", content
        );

        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        String storageKey = storageService.store(file, "pdf");

        assertNotNull(storageKey);
        assertTrue(storageKey.matches("^[0-9a-fA-F-]{36}\\.pdf$"));
        assertFalse(storageKey.contains("sensitive-personal-document"));

        ArgumentCaptor<PutObjectRequest> requestCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(requestCaptor.capture(), any(RequestBody.class));

        PutObjectRequest capturedRequest = requestCaptor.getValue();
        assertEquals(BUCKET, capturedRequest.bucket());
        assertEquals(storageKey, capturedRequest.key());
        assertEquals("application/pdf", capturedRequest.contentType());
        assertEquals(content.length, capturedRequest.contentLength());
    }

    @Test
    void store_twoUploads_produceDistinctStorageKeys() {
        byte[] content = "same text".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile fileOne = new MockMultipartFile("file", "one.txt", "text/plain", content);
        MockMultipartFile fileTwo = new MockMultipartFile("file", "two.txt", "text/plain", content);

        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        String keyOne = storageService.store(fileOne, "txt");
        String keyTwo = storageService.store(fileTwo, "txt");

        assertNotEquals(keyOne, keyTwo);
        verify(s3Client, times(2)).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    void store_emptyFile_throwsIllegalArgumentException() {
        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0]);

        assertThrows(IllegalArgumentException.class, () -> storageService.store(emptyFile, "txt"));
        verify(s3Client, never()).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    void store_unsupportedExtension_throwsIllegalArgumentException() {
        byte[] content = "malicious payload".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "script.exe", "application/octet-stream", content);

        assertThrows(IllegalArgumentException.class, () -> storageService.store(file, "exe"));
        verify(s3Client, never()).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    void store_s3ExceptionDuringUpload_throwsIllegalStateException() {
        byte[] content = "%PDF-1.7 payload".getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", content);

        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(S3Exception.builder().statusCode(503).message("Service Unavailable").build());

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> storageService.store(file, "pdf"));
        assertTrue(ex.getMessage().contains("Failed to store attachment in remote storage"));
    }

    @Test
    void store_sdkClientExceptionDuringUpload_throwsIllegalStateException() {
        byte[] content = "%PDF-1.7 payload".getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", content);

        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(SdkClientException.create("Connection reset"));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> storageService.store(file, "pdf"));
        assertTrue(ex.getMessage().contains("Failed to store attachment in remote storage"));
    }

    @Test
    void loadAsResource_successfulDownload_returnsReadableResourceWithOriginalBytes() throws Exception {
        String storageKey = UUID.randomUUID() + ".txt";
        byte[] content = "downloaded file content".getBytes(StandardCharsets.UTF_8);

        ResponseInputStream<GetObjectResponse> responseStream = new ResponseInputStream<>(
                GetObjectResponse.builder().build(),
                AbortableInputStream.create(new ByteArrayInputStream(content))
        );

        when(s3Client.getObject(any(GetObjectRequest.class))).thenReturn(responseStream);

        Resource resource = storageService.loadAsResource(storageKey);

        assertNotNull(resource);
        assertTrue(resource.exists());
        assertTrue(resource.isReadable());
        assertEquals(storageKey, resource.getFilename());

        try (InputStream in = resource.getInputStream()) {
            assertArrayEquals(content, in.readAllBytes());
        }

        ArgumentCaptor<GetObjectRequest> requestCaptor = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(s3Client).getObject(requestCaptor.capture());
        assertEquals(BUCKET, requestCaptor.getValue().bucket());
        assertEquals(storageKey, requestCaptor.getValue().key());
    }

    @Test
    void loadAsResource_missingObject_throwsResourceNotFoundException() {
        String storageKey = UUID.randomUUID() + ".pdf";

        when(s3Client.getObject(any(GetObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().statusCode(404).message("The specified key does not exist").build());

        ResourceNotFoundException ex = assertThrows(
                ResourceNotFoundException.class,
                () -> storageService.loadAsResource(storageKey)
        );
        assertEquals("Attachment file not found", ex.getMessage());
    }

    @Test
    void loadAsResource_s3Exception404_throwsResourceNotFoundException() {
        String storageKey = UUID.randomUUID() + ".png";

        when(s3Client.getObject(any(GetObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(404).message("Not Found").build());

        ResourceNotFoundException ex = assertThrows(
                ResourceNotFoundException.class,
                () -> storageService.loadAsResource(storageKey)
        );
        assertEquals("Attachment file not found", ex.getMessage());
    }

    @Test
    void loadAsResource_s3Exception500_throwsIllegalStateException() {
        String storageKey = UUID.randomUUID() + ".jpg";

        when(s3Client.getObject(any(GetObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(500).message("Internal R2 Error").build());

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> storageService.loadAsResource(storageKey)
        );
        assertTrue(ex.getMessage().contains("Failed to load attachment from remote storage"));
    }

    @Test
    void loadAndDelete_rejectPathTraversalAndInvalidStorageKeys() {
        String validUuid = UUID.randomUUID().toString();
        String[] invalidKeys = new String[]{
                null,
                "",
                "   ",
                "../" + validUuid + ".pdf",
                "..\\" + validUuid + ".pdf",
                "nested/" + validUuid + ".pdf",
                "nested\\" + validUuid + ".pdf",
                validUuid + ".exe",
                validUuid,
                "not-a-uuid.pdf",
                validUuid + "\0.pdf"
        };

        for (String key : invalidKeys) {
            assertThrows(IllegalArgumentException.class, () -> storageService.loadAsResource(key));
            assertThrows(IllegalArgumentException.class, () -> storageService.deleteIfExists(key));
        }

        verify(s3Client, never()).getObject(any(GetObjectRequest.class));
        verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    void deleteIfExists_successfulDeletion_andRepeatedDeletionIdempotent() {
        String storageKey = UUID.randomUUID() + ".txt";

        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenReturn(DeleteObjectResponse.builder().build());

        storageService.deleteIfExists(storageKey);

        ArgumentCaptor<DeleteObjectRequest> requestCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(requestCaptor.capture());
        assertEquals(BUCKET, requestCaptor.getValue().bucket());
        assertEquals(storageKey, requestCaptor.getValue().key());

        // Repeated deletion call
        storageService.deleteIfExists(storageKey);
        verify(s3Client, times(2)).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    void deleteIfExists_missingKey_treatedIdempotently() {
        String storageKey = UUID.randomUUID() + ".txt";

        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().statusCode(404).message("Key absent").build());

        storageService.deleteIfExists(storageKey);
        verify(s3Client).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    void deleteIfExists_s3Exception404_treatedIdempotently() {
        String storageKey = UUID.randomUUID() + ".txt";

        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(404).message("Not Found").build());

        storageService.deleteIfExists(storageKey);
        verify(s3Client).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    void deleteIfExists_s3Exception500_throwsIllegalStateException() {
        String storageKey = UUID.randomUUID() + ".txt";

        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(500).message("Internal Error").build());

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> storageService.deleteIfExists(storageKey)
        );
        assertTrue(ex.getMessage().contains("Failed to delete attachment from remote storage"));
    }

    @Test
    void constructor_blankBucket_throwsIllegalStateException() {
        assertThrows(IllegalStateException.class, () -> new R2AttachmentStorageService(s3Client, ""));
        assertThrows(IllegalStateException.class, () -> new R2AttachmentStorageService(s3Client, "   "));
        assertThrows(IllegalStateException.class, () -> new R2AttachmentStorageService(s3Client, null));
    }

    @Test
    void constructor_nullS3Client_throwsNullPointerException() {
        assertThrows(NullPointerException.class, () -> new R2AttachmentStorageService(null, BUCKET));
    }
}
