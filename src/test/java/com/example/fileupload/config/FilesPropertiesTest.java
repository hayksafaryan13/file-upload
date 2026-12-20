package com.example.fileupload.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class FilesPropertiesTest {

    private static FilesProperties create(String maxFile, String maxRequest, int maxBatch, List<String> types) {
        return new FilesProperties(Path.of("uploads"), DataSize.parse(maxFile), DataSize.parse(maxRequest), maxBatch, types);
    }

    @Test
    void acceptsDefaultsAndUsesBinaryUnits() {
        FilesProperties p = create("2MB", "22MB", 10, List.of("image/png", "image/jpeg", "application/pdf"));
        assertEquals(2_097_152, p.maxFileSizeBytes());
        assertEquals(23_068_672, p.maxRequestSizeBytes());
    }

    @Test
    void normalizesAllowlist() {
        FilesProperties p = create("2MB", "22MB", 10, List.of(" IMAGE/PNG ", "image/png", "", "application/pdf"));
        assertEquals(List.of("image/png", "application/pdf"), p.allowedContentTypes());
    }

    @Test
    void rejectsNonPositiveFileSize() {
        var e = assertThrows(IllegalArgumentException.class, () -> create("0B", "22MB", 10, List.of("image/png")));
        assertTrue(e.getMessage().contains("files.max-file-size"));
    }

    @Test
    void rejectsRequestLimitNotAboveFileLimit() {
        var e = assertThrows(IllegalArgumentException.class, () -> create("2MB", "2MB", 10, List.of("image/png")));
        assertTrue(e.getMessage().contains("files.max-request-size"));
    }

    @Test
    void rejectsNonPositiveBatchLimit() {
        var e = assertThrows(IllegalArgumentException.class, () -> create("2MB", "22MB", 0, List.of("image/png")));
        assertTrue(e.getMessage().contains("files.max-batch-files"));
    }

    @Test
    void rejectsEmptyAllowlist() {
        assertThrows(IllegalArgumentException.class, () -> create("2MB", "22MB", 10, List.of()));
        assertThrows(IllegalArgumentException.class, () -> create("2MB", "22MB", 10, null));
    }

    @Test
    void rejectsTypeThatCannotBeDetected() {
        var e = assertThrows(IllegalArgumentException.class, () -> create("2MB", "22MB", 10, List.of("image/gif")));
        assertTrue(e.getMessage().contains("image/gif"));
    }

    @Test
    void rejectsMissingUploadDir() {
        assertThrows(IllegalArgumentException.class, () -> new FilesProperties(
                null, DataSize.parse("2MB"), DataSize.parse("22MB"), 10, List.of("image/png")));
    }
}
