package com.example.fileupload.error;

import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * An error that should reach the client as an {@link ApiError}.
 * Use the factory methods so every error has the right status and message.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final ErrorCode code;
    private final Map<String, Object> details;

    public ApiException(HttpStatus status, ErrorCode code, String message, Map<String, Object> details, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
        this.details = details;
    }

    public static ApiException invalidRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_REQUEST, message, null, null);
    }

    public static ApiException emptyFile() {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.EMPTY_FILE, "File is empty.", null, null);
    }

    public static ApiException fileTooLarge(long limitBytes) {
        return new ApiException(HttpStatus.CONTENT_TOO_LARGE, ErrorCode.MAX_SIZE_EXCEEDED,
                "File too large. Max " + limitBytes + " bytes.", Map.of("limitBytes", limitBytes), null);
    }

    public static ApiException requestTooLarge(long limitBytes) {
        return new ApiException(HttpStatus.CONTENT_TOO_LARGE, ErrorCode.MAX_SIZE_EXCEEDED,
                "Request too large. Max " + limitBytes + " bytes.",
                Map.of("limitBytes", limitBytes, "scope", "REQUEST"), null);
    }

    public static ApiException unsupportedType(Iterable<String> allowedTypes) {
        return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ErrorCode.UNSUPPORTED_TYPE,
                "Allowed types: " + String.join(", ", allowedTypes), null, null);
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, "File not found.", null, null);
    }

    /** The cause is only for logging; the client gets a generic message (NFR-07). */
    public static ApiException internalError(Throwable cause) {
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                "Internal server error.", null, cause);
    }

    public HttpStatus status() {
        return status;
    }

    public ErrorCode code() {
        return code;
    }

    public Map<String, Object> details() {
        return details;
    }

    public ApiError toApiError() {
        return new ApiError(code, getMessage(), details);
    }
}
