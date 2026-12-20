package com.example.fileupload.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.fileupload.config.FilesProperties;
import com.example.fileupload.config.UploadDirectory;
import com.example.fileupload.error.ApiException;
import com.example.fileupload.error.ErrorCode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

class FileStorageTest {

    private static final long NOW = 1_760_954_400_000L;

    @TempDir
    Path root;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private FileStorage storage;

    @BeforeEach
    void setUp() {
        storage = newStorage(jsonMapper);
    }

    private FileStorage newStorage(JsonMapper mapper) {
        FilesProperties properties = new FilesProperties(root, DataSize.parse("2MB"), DataSize.parse("22MB"), 10,
                List.of("image/png", "image/jpeg", "application/pdf"));
        Clock clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC);
        return new FileStorage(new UploadDirectory(properties), mapper, clock);
    }

    private FileMetadata store(String filename, String content) {
        return storage.store(stream(content), filename, "application/pdf");
    }

    private static InputStream stream(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }

    private List<String> filesIn(Path dir) throws IOException {
        try (Stream<Path> paths = Files.list(dir)) {
            return paths.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    private void writeSidecar(FileMetadata metadata) throws IOException {
        Files.write(root.resolve(metadata.id() + ".json"), jsonMapper.writeValueAsBytes(metadata));
        Files.writeString(root.resolve(metadata.id()), "bytes of " + metadata.id());
    }

    @Test
    void storesBytesAndSidecar() throws IOException {
        FileMetadata meta = store("dir/report.pdf", "%PDF-hello");

        assertTrue(FileIds.isValid(meta.id()));
        assertTrue(meta.id().startsWith("f_" + NOW + "_"));
        assertEquals("report.pdf", meta.filename());
        assertEquals("application/pdf", meta.contentType());
        assertEquals(10, meta.size());
        assertEquals(Instant.ofEpochMilli(NOW), meta.createdAt());

        assertEquals("%PDF-hello", Files.readString(storage.contentPath(meta.id())));
        assertEquals(List.of(".staging", meta.id(), meta.id() + ".json"), filesIn(root));
        assertEquals(List.of(), filesIn(root.resolve(".staging")));
        assertEquals(Optional.of(meta), storage.find(meta.id()));
    }

    @Test
    void sidecarIsReadableJson() throws IOException {
        FileMetadata meta = store("a.pdf", "%PDF-x");
        String json = Files.readString(root.resolve(meta.id() + ".json"));
        assertTrue(json.contains("\"createdAt\":\"2025-10-20T10:00:00Z\""), json);
        assertTrue(json.contains("\"filename\":\"a.pdf\""), json);
    }

    @Test
    void sameNameGetsSeparateIds() throws IOException {
        FileMetadata first = store("same.pdf", "first");
        FileMetadata second = store("same.pdf", "second");

        assertTrue(!first.id().equals(second.id()));
        assertEquals("first", Files.readString(storage.contentPath(first.id())));
        assertEquals("second", Files.readString(storage.contentPath(second.id())));
    }

    @Test
    void concurrentUploadsWithSameNameDoNotOverwriteEachOther() throws Exception {
        int uploads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(uploads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<FileMetadata>> results = new ArrayList<>();
            for (int i = 0; i < uploads; i++) {
                String content = "content " + i;
                Callable<FileMetadata> task = () -> {
                    start.await();
                    return store("same.pdf", content);
                };
                results.add(pool.submit(task));
            }
            start.countDown();

            var ids = new HashSet<String>();
            for (int i = 0; i < uploads; i++) {
                FileMetadata meta = results.get(i).get();
                ids.add(meta.id());
                assertEquals("content " + i, Files.readString(storage.contentPath(meta.id())));
            }
            assertEquals(uploads, ids.size());
            assertEquals(uploads, storage.list().size());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void failedWriteLeavesNothingBehind() throws IOException {
        InputStream failing = new InputStream() {
            private int count;

            @Override
            public int read() throws IOException {
                if (count++ > 1000) {
                    throw new IOException("connection lost");
                }
                return 'x';
            }
        };

        ApiException e = assertThrows(ApiException.class, () -> storage.store(failing, "a.pdf", "application/pdf"));
        assertEquals(ErrorCode.INTERNAL_ERROR, e.code());
        assertEquals("Internal server error.", e.getMessage());
        assertEquals(List.of(".staging"), filesIn(root));
        assertEquals(List.of(), filesIn(root.resolve(".staging")));
        assertEquals(List.of(), storage.list());
    }

    @Test
    void failedSidecarWriteRemovesPublishedBytes() throws IOException {
        SimpleModule failing = new SimpleModule().addSerializer(FileMetadata.class, new ValueSerializer<>() {
            @Override
            public void serialize(FileMetadata value, JsonGenerator gen, SerializationContext ctxt) {
                ctxt.reportMappingProblem("simulated metadata failure");
            }
        });
        FileStorage failingStorage = newStorage(JsonMapper.builder().addModule(failing).build());

        ApiException e = assertThrows(ApiException.class,
                () -> failingStorage.store(stream("%PDF-x"), "a.pdf", "application/pdf"));
        assertEquals(ErrorCode.INTERNAL_ERROR, e.code());
        assertEquals(List.of(".staging"), filesIn(root));
        assertEquals(List.of(), filesIn(root.resolve(".staging")));
    }

    @Test
    void emptyStorageListsNothing() {
        assertEquals(List.of(), storage.list());
    }

    @Test
    void listSortsNewestFirstThenById() throws IOException {
        FileMetadata old = new FileMetadata("f_1000000000000_aaaaaa", "old.pdf", "application/pdf", 1,
                Instant.ofEpochMilli(1_000_000_000_000L));
        FileMetadata tieB = new FileMetadata("f_2000000000000_bbbbbb", "b.pdf", "application/pdf", 1,
                Instant.ofEpochMilli(2_000_000_000_000L));
        FileMetadata tieA = new FileMetadata("f_2000000000000_aaaaaa", "a.pdf", "application/pdf", 1,
                Instant.ofEpochMilli(2_000_000_000_000L));
        writeSidecar(old);
        writeSidecar(tieB);
        writeSidecar(tieA);

        assertEquals(List.of(tieA, tieB, old), storage.list());
    }

    @Test
    void listAndFindIgnoreUncommittedAndForeignFiles() throws IOException {
        FileMetadata committed = store("ok.pdf", "%PDF-ok");
        // Bytes without a sidecar (crash before commit), leftover staging files, junk and a broken sidecar.
        Files.writeString(root.resolve("f_1760954400000_abcdef"), "orphan bytes");
        Files.writeString(root.resolve(".staging").resolve("upload-123.tmp"), "partial");
        Files.writeString(root.resolve("notes.json"), "{}");
        Files.writeString(root.resolve("f_1760954400000_badbad.json"), "not json");

        assertEquals(List.of(committed), storage.list());
        assertEquals(Optional.empty(), storage.find("f_1760954400000_abcdef"));
        assertThrows(ApiException.class, () -> storage.find("f_1760954400000_badbad"));
    }

    @Test
    void findRejectsMalformedAndUnknownIds() {
        assertEquals(Optional.empty(), storage.find("f_1760954400000_000000"));
        assertEquals(Optional.empty(), storage.find("../secret"));
        assertEquals(Optional.empty(), storage.find("f_1760954400000_ABCDEF"));
        assertEquals(Optional.empty(), storage.find(null));
        assertThrows(IllegalArgumentException.class, () -> storage.contentPath("../secret"));
    }

    @Test
    void filesSurviveRestart() throws IOException {
        FileMetadata meta = store("keep.pdf", "%PDF-keep");

        FileStorage afterRestart = newStorage(jsonMapper);
        assertEquals(List.of(meta), afterRestart.list());
        assertEquals("%PDF-keep", Files.readString(afterRestart.contentPath(meta.id())));
    }

    @Test
    void storesUploadedBytesExactly() throws IOException {
        byte[] content = new byte[300_000];
        for (int i = 0; i < content.length; i++) {
            content[i] = (byte) i;
        }
        FileMetadata meta = storage.store(new ByteArrayInputStream(content), "bin.png", "image/png");
        assertEquals(content.length, meta.size());
        assertArrayEquals(content, Files.readAllBytes(storage.contentPath(meta.id())));
    }
}
