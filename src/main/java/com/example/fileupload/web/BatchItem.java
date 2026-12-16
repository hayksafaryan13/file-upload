package com.example.fileupload.web;

import com.example.fileupload.error.ApiException;
import com.example.fileupload.error.ErrorCode;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/** One entry of the batch response: {@code meta} when status is OK, {@code error}/{@code message} when ERROR. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BatchItem(
        String filename,
        Status status,
        FileResponse meta,
        ErrorCode error,
        String message,
        Map<String, Object> details) {

    public enum Status { OK, ERROR }

    public static BatchItem ok(String filename, FileResponse meta) {
        return new BatchItem(filename, Status.OK, meta, null, null, null);
    }

    public static BatchItem error(String filename, ApiException e) {
        return new BatchItem(filename, Status.ERROR, null, e.code(), e.getMessage(), e.details());
    }
}
