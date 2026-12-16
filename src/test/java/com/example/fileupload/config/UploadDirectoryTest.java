package com.example.fileupload.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

class UploadDirectoryTest {

    @TempDir
    Path root;

    private UploadDirectory create() {
        return new UploadDirectory(new FilesProperties(root, DataSize.parse("2MB"), DataSize.parse("22MB"), 10,
                List.of("image/png")));
    }

    @Test
    void createsStagingFolder() {
        UploadDirectory dir = create();
        assertEquals(root.toAbsolutePath().normalize(), dir.root());
        assertTrue(Files.isDirectory(dir.staging()));
    }

    @Test
    void deletesLeftoverStagingEntriesButKeepsCommittedFiles() throws IOException {
        Path staging = Files.createDirectories(root.resolve(".staging"));
        Path leftover = Files.writeString(staging.resolve("upload-1.tmp"), "partial");
        Path emptyDir = Files.createDirectory(staging.resolve("some-dir"));
        Path committed = Files.writeString(root.resolve("f_1760954400000_abcdef"), "bytes");

        create();

        assertFalse(Files.exists(leftover));
        assertFalse(Files.exists(emptyDir));
        assertTrue(Files.exists(committed));
    }

    @Test
    void keepsStartingWhenALeftoverCannotBeDeleted() throws IOException {
        Path staging = Files.createDirectories(root.resolve(".staging"));
        Path nonEmptyDir = Files.createDirectory(staging.resolve("dir"));
        Files.writeString(nonEmptyDir.resolve("x"), "x");

        UploadDirectory dir = create();

        assertTrue(Files.isDirectory(dir.staging()));
    }
}
