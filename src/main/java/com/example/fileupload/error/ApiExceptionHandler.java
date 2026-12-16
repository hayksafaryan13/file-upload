package com.example.fileupload.error;

import com.example.fileupload.config.FilesProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.tomcat.util.http.fileupload.impl.FileCountLimitExceededException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

/** Turns exceptions into the JSON error responses from the spec. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private final FilesProperties properties;

    public ApiExceptionHandler(FilesProperties properties) {
        this.properties = properties;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(ApiException e) {
        return ResponseEntity.status(e.status()).body(e.toApiError());
    }

    /**
     * The multipart parser hit a limit. Spring reports Tomcat's part-count limit (maxPartCount) the same way
     * as its byte limits, but too many parts is a wrong request shape (400), not a size error (413).
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleParserLimit(MaxUploadSizeExceededException e) {
        if (isPartCountLimit(e)) {
            return handleApiException(ApiException.invalidRequest("Too many parts in request."));
        }
        return handleApiException(ApiException.requestTooLarge(properties.maxRequestSizeBytes()));
    }

    private static boolean isPartCountLimit(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof FileCountLimitExceededException) {
                return true;
            }
        }
        return false;
    }

    /** Any other multipart parse failure, e.g. a broken boundary. */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ApiError> handleMultipartError(MultipartException e) {
        return handleApiException(ApiException.invalidRequest("Malformed multipart request."));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiError> handleWrongMediaType(HttpMediaTypeNotSupportedException e) {
        ApiError body = new ApiError(ErrorCode.INVALID_REQUEST, "Content-Type must be multipart/form-data.", null);
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception e, HttpServletRequest request) throws Exception {
        if (e instanceof ErrorResponse) {
            // Spring's own errors (unknown URL, wrong method, ...): rethrowing keeps Spring's default response.
            throw e;
        }
        log.error("Unexpected error for {} {}", request.getMethod(), request.getRequestURI(), e);
        return handleApiException(ApiException.internalError(e));
    }
}
