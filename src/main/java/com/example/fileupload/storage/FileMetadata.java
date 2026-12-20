package com.example.fileupload.storage;

import java.time.Instant;

/** What is saved in the {@code <id>.json} sidecar next to the file bytes. */
public record FileMetadata(String id, String filename, String contentType, long size, Instant createdAt) {
}
