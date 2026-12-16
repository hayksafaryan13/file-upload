package com.example.fileupload.validation;

import com.example.fileupload.config.FilesProperties;
import com.example.fileupload.error.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Checks one uploaded file in the order required by FR-06: empty, then too large, then type (FR-07).
 */
@Component
public class FileValidator {

    private static final Logger log = LoggerFactory.getLogger(FileValidator.class);

    private final FilesProperties properties;

    public FileValidator(FilesProperties properties) {
        this.properties = properties;
    }

    /**
     * Returns the detected type of a valid file.
     *
     * @throws ApiException EMPTY_FILE, MAX_SIZE_EXCEEDED or UNSUPPORTED_TYPE
     */
    public FileType validate(MultipartFile file) {
        if (file.getSize() == 0) {
            throw ApiException.emptyFile();
        }
        if (file.getSize() > properties.maxFileSizeBytes()) {
            throw ApiException.fileTooLarge(properties.maxFileSizeBytes());
        }

        FileType detected = FileType.detect(readHeader(file)).orElse(null);
        if (detected == null || !properties.allowedContentTypes().contains(detected.mimeType())) {
            throw unsupportedType();
        }

        String declared = normalizeDeclaredType(file.getContentType());
        boolean generic = declared.isEmpty() || declared.equals("application/octet-stream");
        if (!generic && !detected.matchesDeclaredType(declared)) {
            throw unsupportedType();
        }
        return detected;
    }

    /** "IMAGE/JPEG; charset=x" becomes "image/jpeg"; null becomes "". */
    static String normalizeDeclaredType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semicolon = contentType.indexOf(';');
        String type = semicolon >= 0 ? contentType.substring(0, semicolon) : contentType;
        return type.trim().toLowerCase(Locale.ROOT);
    }

    private static byte[] readHeader(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(FileType.HEADER_LENGTH);
        } catch (IOException e) {
            log.error("Could not read uploaded part '{}': {}", file.getName(), e.toString());
            throw ApiException.internalError(e);
        }
    }

    private ApiException unsupportedType() {
        return ApiException.unsupportedType(properties.allowedContentTypes());
    }
}
