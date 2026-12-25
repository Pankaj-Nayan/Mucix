package com.mucix.mucix_backend.storage;

import com.mucix.mucix_backend.common.exception.ResourceNotFoundException;
import com.mucix.mucix_backend.common.exception.StorageOperationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class LocalFileStorageService implements FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorageService.class);

    private final Path root;

    public LocalFileStorageService(Path storageRoot) {
        this.root = storageRoot;
    }

    @Override
    public String store(MultipartFile file, String directory, String extension) {
        String fileName = UUID.randomUUID() + "." + extension;
        String relative = directory + "/" + fileName;
        Path target = resolve(relative);
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return relative;
        } catch (IOException e) {
            throw new StorageOperationException("Failed to store file", e);
        }
    }

    @Override
    public Resource loadAsResource(String relativePath) {
        Path path = resolve(relativePath);
        if (!Files.isRegularFile(path)) {
            throw new ResourceNotFoundException("Requested file is no longer available in storage");
        }
        return new FileSystemResource(path);
    }

    @Override
    public Path resolve(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new StorageOperationException("Empty storage path");
        }
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root)) {
            throw new StorageOperationException("Path escapes storage root");
        }
        return resolved;
    }

    @Override
    public boolean exists(String relativePath) {
        return relativePath != null && Files.isRegularFile(resolve(relativePath));
    }

    @Override
    public long size(String relativePath) {
        try {
            return Files.size(resolve(relativePath));
        } catch (IOException e) {
            throw new StorageOperationException("Cannot read file size", e);
        }
    }

    @Override
    public void delete(String relativePath) {
        if (relativePath == null) {
            return;
        }
        try {
            Files.deleteIfExists(resolve(relativePath));
        } catch (IOException e) {
            log.warn("Could not delete {}: {}", relativePath, e.getMessage());
        }
    }

    @Override
    public void deleteDirectory(String relativeDirectory) {
        if (relativeDirectory == null) {
            return;
        }
        Path dir = resolve(relativeDirectory);
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    log.warn("Could not delete {}: {}", p, e.getMessage());
                }
            });
        } catch (IOException e) {
            log.warn("Could not walk {}: {}", dir, e.getMessage());
        }
    }
}
