package com.example.fileupload.config;

import com.example.fileupload.validation.FileType;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * The {@code files.*} settings from application.properties (NFR-03).
 * The values are checked when they are bound, so bad settings stop the app at startup (NFR-08).
 */
@ConfigurationProperties("files")
public record FilesProperties(
        Path uploadDir,
        DataSize maxFileSize,
        DataSize maxRequestSize,
        int maxBatchFiles,
        List<String> allowedContentTypes) {

    public FilesProperties {
        if (uploadDir == null) {
            throw new IllegalArgumentException("files.upload-dir must be set");
        }
        if (maxFileSize == null || maxFileSize.toBytes() <= 0) {
            throw new IllegalArgumentException("files.max-file-size must be positive, got " + maxFileSize);
        }
        if (maxRequestSize == null || maxRequestSize.toBytes() <= maxFileSize.toBytes()) {
            throw new IllegalArgumentException("files.max-request-size (" + maxRequestSize
                    + ") must be larger than files.max-file-size (" + maxFileSize + ")");
        }
        if (maxBatchFiles <= 0) {
            throw new IllegalArgumentException("files.max-batch-files must be positive, got " + maxBatchFiles);
        }
        allowedContentTypes = normalizeAllowlist(allowedContentTypes);
    }

    private static List<String> normalizeAllowlist(List<String> types) {
        List<String> result = (types == null ? List.<String>of() : types).stream()
                .map(type -> type.trim().toLowerCase(Locale.ROOT))
                .filter(type -> !type.isEmpty())
                .distinct()
                .toList();
        if (result.isEmpty()) {
            throw new IllegalArgumentException("files.allowed-content-types must contain at least one type");
        }
        for (String type : result) {
            if (FileType.fromMimeType(type).isEmpty()) {
                throw new IllegalArgumentException("files.allowed-content-types contains '" + type
                        + "', which the service cannot detect. Supported: " + FileType.supportedMimeTypes());
            }
        }
        return result;
    }

    public long maxFileSizeBytes() {
        return maxFileSize.toBytes();
    }

    public long maxRequestSizeBytes() {
        return maxRequestSize.toBytes();
    }
}
