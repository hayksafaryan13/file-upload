package com.example.fileupload.storage;

import com.example.fileupload.config.UploadDirectory;
import com.example.fileupload.error.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stores uploads on disk (NFR-05, NFR-06).
 *
 * <p>Layout of the upload directory:
 * <ul>
 *   <li>{@code <id>} - the file bytes</li>
 *   <li>{@code <id>.json} - the metadata sidecar; a file only counts as saved once this exists</li>
 *   <li>{@code .staging/} - temp files while an upload is being written</li>
 * </ul>
 */
@Component
public class FileStorage {

    private static final Logger log = LoggerFactory.getLogger(FileStorage.class);

    private static final String SIDECAR_SUFFIX = ".json";

    /** Newest first, then by ID for equal timestamps (FR-03). */
    private static final Comparator<FileMetadata> NEWEST_FIRST =
            Comparator.comparing(FileMetadata::createdAt).reversed().thenComparing(FileMetadata::id);

    private final Path root;
    private final Path staging;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public FileStorage(UploadDirectory uploadDirectory, JsonMapper jsonMapper, Clock clock) {
        this.root = uploadDirectory.root();
        this.staging = uploadDirectory.staging();
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /**
     * Saves the content under a new ID and returns its metadata.
     *
     * @throws ApiException INTERNAL_ERROR if anything goes wrong; nothing is left behind in that case
     */
    public FileMetadata store(InputStream content, String originalFilename, String contentType) {
        String filename = Filenames.sanitize(originalFilename);
        Path tempBytes = null;
        Path tempSidecar = null;
        Path bytes = null;
        try {
            // 1. Stream the upload into the staging folder.
            tempBytes = Files.createTempFile(staging, "upload-", ".tmp");
            long size;
            try (OutputStream out = Files.newOutputStream(tempBytes)) {
                size = content.transferTo(out);
            }

            // 2. Pick an ID that nobody else has taken.
            FileMetadata metadata = reserveId(filename, contentType, size);
            bytes = root.resolve(metadata.id());

            // 3. Publish the bytes, then the sidecar. Each move is atomic.
            Files.move(tempBytes, bytes, StandardCopyOption.ATOMIC_MOVE);
            tempSidecar = Files.createTempFile(staging, "meta-", ".tmp");
            Files.write(tempSidecar, jsonMapper.writeValueAsBytes(metadata));
            Files.move(tempSidecar, sidecarPath(metadata.id()), StandardCopyOption.ATOMIC_MOVE);
            return metadata;
        } catch (IOException | JacksonException e) {
            log.error("Could not store upload '{}': {}", filename, e.toString());
            deleteQuietly(tempBytes);
            deleteQuietly(tempSidecar);
            deleteQuietly(bytes);
            throw ApiException.internalError(e);
        }
    }

    /**
     * Creates an empty file named after a new ID. createFile fails if the name already exists, so two
     * uploads can never get the same ID. The bytes are later moved over this placeholder.
     */
    private FileMetadata reserveId(String filename, String contentType, long size) throws IOException {
        while (true) {
            long now = clock.millis();
            String id = FileIds.newId(now);
            try {
                Files.createFile(root.resolve(id));
                return new FileMetadata(id, filename, contentType, size, Instant.ofEpochMilli(now));
            } catch (FileAlreadyExistsException e) {
                // Same millisecond and same random suffix: try again with a new ID.
            }
        }
    }

    /** All committed files, newest first. Files without a sidecar are not committed and are skipped. */
    public List<FileMetadata> list() {
        try (Stream<Path> paths = Files.list(root)) {
            return paths
                    .filter(path -> isSidecarName(path.getFileName().toString()))
                    .map(this::readSidecarIfPossible)
                    .flatMap(Optional::stream)
                    .sorted(NEWEST_FIRST)
                    .toList();
        } catch (IOException e) {
            log.error("Could not list upload directory {}: {}", root, e.toString());
            throw ApiException.internalError(e);
        }
    }

    /** Metadata of a committed file, or empty if the ID is malformed or unknown. */
    public Optional<FileMetadata> find(String id) {
        if (!FileIds.isValid(id)) {
            return Optional.empty();
        }
        Path sidecar = sidecarPath(id);
        if (!Files.exists(sidecar)) {
            return Optional.empty();
        }
        try {
            return Optional.of(readSidecar(sidecar));
        } catch (IOException | JacksonException e) {
            log.error("Could not read metadata of file {}: {}", id, e.toString());
            throw ApiException.internalError(e);
        }
    }

    /** Where the bytes of a file are stored. The ID must be valid. */
    public Path contentPath(String id) {
        if (!FileIds.isValid(id)) {
            throw new IllegalArgumentException("Invalid file id");
        }
        return root.resolve(id);
    }

    private Path sidecarPath(String id) {
        return root.resolve(id + SIDECAR_SUFFIX);
    }

    private static boolean isSidecarName(String name) {
        return name.endsWith(SIDECAR_SUFFIX)
                && FileIds.isValid(name.substring(0, name.length() - SIDECAR_SUFFIX.length()));
    }

    private FileMetadata readSidecar(Path sidecar) throws IOException {
        return jsonMapper.readValue(Files.readAllBytes(sidecar), FileMetadata.class);
    }

    private Optional<FileMetadata> readSidecarIfPossible(Path sidecar) {
        try {
            return Optional.of(readSidecar(sidecar));
        } catch (IOException | JacksonException e) {
            log.warn("Skipping unreadable metadata file {}: {}", sidecar.getFileName(), e.toString());
            return Optional.empty();
        }
    }

    private static void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("Could not delete {}: {}", path, e.toString());
        }
    }
}
