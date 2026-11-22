package com.supportai.ticket.attachment.service;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

/**
 * Service contract for ticket attachment storage.
 * Implementations provide local filesystem or remote object storage.
 */
public interface AttachmentStorageService {

    /**
     * Streams a validated uploaded file into storage under a generated opaque UUID filename.
     *
     * @param file the uploaded file
     * @param validatedExtension the validated lowercase extension without leading dot
     * @return the opaque storage key (never containing directory paths or original client filenames)
     */
    String store(MultipartFile file, String validatedExtension);

    /**
     * Loads a stored attachment file as a Spring Resource after validating key format.
     *
     * @param storageKey the opaque storage key
     * @return readable Spring Resource
     */
    Resource loadAsResource(String storageKey);

    /**
     * Deletes a stored attachment file if present. Missing files are treated idempotently.
     *
     * @param storageKey the opaque storage key
     */
    void deleteIfExists(String storageKey);
}
