package com.example.fileupload.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Prepares the upload directory and its {@code .staging} folder at startup (NFR-08).
 * If the directory cannot be created or written, the application does not start.
 */
@Component
public class UploadDirectory {

    private static final Logger log = LoggerFactory.getLogger(UploadDirectory.class);

    private final Path root;
    private final Path staging;

    public UploadDirectory(FilesProperties properties) {
        this.root = properties.uploadDir().toAbsolutePath().normalize();
        this.staging = root.resolve(".staging");
        try {
            Files.createDirectories(staging);
            deleteLeftoverStagingFiles();
            // isWritable() is unreliable on some systems, so really write a file.
            Path probe = Files.createTempFile(staging, "probe-", ".tmp");
            Files.delete(probe);
        } catch (IOException | SecurityException e) {
            log.error("Upload directory {} cannot be created or written: {}", root, e.toString());
            throw new IllegalStateException("Upload directory " + root + " cannot be created or written", e);
        }
        log.info("Storing uploads in {}", root);
    }

    /** Uploads that were interrupted by a crash or shutdown leave temp files behind; they are never needed. */
    private void deleteLeftoverStagingFiles() throws IOException {
        List<Path> leftovers;
        try (Stream<Path> entries = Files.list(staging)) {
            leftovers = entries.toList();
        }
        for (Path leftover : leftovers) {
            try {
                Files.deleteIfExists(leftover);
            } catch (IOException e) {
                log.warn("Could not delete leftover staging entry {}: {}", leftover, e.toString());
            }
        }
        if (!leftovers.isEmpty()) {
            log.info("Deleted {} leftover staging entries", leftovers.size());
        }
    }

    public Path root() {
        return root;
    }

    public Path staging() {
        return staging;
    }
}
