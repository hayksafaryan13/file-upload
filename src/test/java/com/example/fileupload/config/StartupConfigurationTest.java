package com.example.fileupload.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.fileupload.FileuploadApplication;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.util.unit.DataSize;

/** Starts the real application (without a web server) to check configuration loading and startup checks (S-07). */
class StartupConfigurationTest {

    @TempDir
    Path home;

    @TempDir
    Path uploads;

    private ConfigurableApplicationContext start(String... extraArgs) {
        return startWithUploadDir(uploads, extraArgs);
    }

    private ConfigurableApplicationContext startWithUploadDir(Path uploadDir, String... extraArgs) {
        List<String> args = new ArrayList<>(List.of(
                "--user.home=" + home, "--files.upload-dir=" + uploadDir, "--spring.main.banner-mode=off"));
        args.addAll(List.of(extraArgs));
        return new SpringApplicationBuilder(FileuploadApplication.class)
                .web(WebApplicationType.NONE)
                .run(args.toArray(String[]::new));
    }

    private void writeExternalFile(String content) throws IOException {
        Path dir = Files.createDirectories(home.resolve(".spring"));
        Files.writeString(dir.resolve("file-upload.properties"), content);
    }

    private static String rootCauseMessage(Throwable t) {
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getMessage();
    }

    @Test
    void usesBundledDefaultsWhenExternalFileIsMissing() {
        try (var context = start()) {
            FilesProperties p = context.getBean(FilesProperties.class);
            assertEquals(2_097_152, p.maxFileSizeBytes());
            assertEquals(23_068_672, p.maxRequestSizeBytes());
            assertEquals(10, p.maxBatchFiles());
            assertEquals(List.of("image/png", "image/jpeg", "application/pdf"), p.allowedContentTypes());
            assertEquals("23068672B", context.getEnvironment().getProperty("spring.servlet.multipart.max-request-size",
                    DataSize.class).toString());
            assertTrue(Files.isDirectory(uploads.resolve(".staging")));
        }
    }

    @Test
    void externalFileOverridesBundledDefaults() throws IOException {
        writeExternalFile("files.max-file-size=3MB\nfiles.max-request-size=4MB\n");
        try (var context = start()) {
            FilesProperties p = context.getBean(FilesProperties.class);
            assertEquals(3_145_728, p.maxFileSizeBytes());
            // The multipart parser limit follows files.max-request-size.
            assertEquals("4194304B", context.getEnvironment().getProperty("spring.servlet.multipart.max-request-size",
                    DataSize.class).toString());
        }
    }

    @Test
    void systemPropertyOverridesExternalFile() throws IOException {
        writeExternalFile("files.max-batch-files=5\n");
        System.setProperty("files.max-batch-files", "7");
        try (var context = start()) {
            assertEquals(7, context.getBean(FilesProperties.class).maxBatchFiles());
        } finally {
            System.clearProperty("files.max-batch-files");
        }
    }

    @Test
    void failsOnUndetectableAllowedType() {
        Exception e = assertThrows(Exception.class, () -> start("--files.allowed-content-types=image/png,image/gif"));
        assertTrue(rootCauseMessage(e).contains("image/gif"));
    }

    @Test
    void failsOnInvalidLimits() {
        Exception e = assertThrows(Exception.class, () -> start("--files.max-request-size=1MB"));
        assertTrue(rootCauseMessage(e).contains("files.max-request-size"));
    }

    @Test
    void failsWhenUploadDirCannotBeCreated() throws IOException {
        Path regularFile = Files.writeString(home.resolve("not-a-directory"), "x");
        Exception e = assertThrows(Exception.class, () -> startWithUploadDir(regularFile.resolve("uploads")));
        boolean found = false;
        for (Throwable t = e; t != null; t = t.getCause()) {
            found |= String.valueOf(t.getMessage()).contains("cannot be created or written");
        }
        assertTrue(found);
    }
}
