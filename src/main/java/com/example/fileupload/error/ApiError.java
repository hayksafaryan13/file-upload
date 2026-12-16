package com.example.fileupload.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/** JSON error body, e.g. {@code {"error":"NOT_FOUND","message":"File not found."}}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(ErrorCode error, String message, Map<String, Object> details) {
}
