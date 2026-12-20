package com.example.fileupload.error;

/** The only error codes the API returns (error table, page 2 of the spec). */
public enum ErrorCode {
    INVALID_REQUEST,
    EMPTY_FILE,
    MAX_SIZE_EXCEEDED,
    UNSUPPORTED_TYPE,
    NOT_FOUND,
    INTERNAL_ERROR
}
