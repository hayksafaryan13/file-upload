package com.example.fileupload.web;

import com.example.fileupload.storage.FileMetadata;
import java.time.Instant;

/** One entry of GET /api/files (FR-03). */
public record FileSummary(String id, String filename, long size, Instant createdAt) {

    public static FileSummary from(FileMetadata metadata) {
        return new FileSummary(metadata.id(), metadata.filename(), metadata.size(), metadata.createdAt());
    }
}
