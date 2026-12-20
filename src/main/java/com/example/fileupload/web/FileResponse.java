package com.example.fileupload.web;

import com.example.fileupload.storage.FileMetadata;
import java.time.Instant;

/** Metadata returned after an upload. {@code downloadUrl} includes the deployed context path. */
public record FileResponse(
        String id,
        String filename,
        String contentType,
        long size,
        String downloadUrl,
        Instant createdAt) {

    public static FileResponse from(FileMetadata metadata, String contextPath) {
        return new FileResponse(metadata.id(), metadata.filename(), metadata.contentType(), metadata.size(),
                contextPath + "/api/files/" + metadata.id(), metadata.createdAt());
    }
}
