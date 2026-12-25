package com.mucix.mucix_backend.storage;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;

/**
 * Stores audio binaries on disk. All paths exchanged with callers are
 * <em>relative</em> to the shared storage root so that the Python service
 * (which mounts the same directory) can resolve them as well.
 */
public interface FileStorageService {

    /**
     * Stores the file under {@code directory} using a generated unique name.
     *
     * @return the relative storage path of the new file
     */
    String store(MultipartFile file, String directory, String extension);

    Resource loadAsResource(String relativePath);

    /**
     * Resolves a relative path to an absolute path, rejecting anything outside the storage root.
     */
    Path resolve(String relativePath);

    boolean exists(String relativePath);

    long size(String relativePath);

    void delete(String relativePath);

    void deleteDirectory(String relativeDirectory);
}
