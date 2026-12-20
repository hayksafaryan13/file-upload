package com.example.fileupload.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

import com.example.fileupload.config.UploadDirectory;
import com.example.fileupload.storage.FileStorage;
import com.example.fileupload.validation.TestFiles;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpResponse;
import java.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

/** S-05: the disk write fails after staging has started. */
class StorageFailureTest extends HttpTestBase {

    private static final String BROKEN = "broken.pdf";

    @MockitoSpyBean
    FileStorage storage;

    @Autowired
    UploadDirectory uploadDirectory;

    @Autowired
    Clock clock;

    @BeforeEach
    void failWritesOfBrokenFile() {
        // A real FileStorage, but the upload stream breaks while it is being copied into .staging.
        FileStorage realStorage = new FileStorage(uploadDirectory, jsonMapper, clock);
        InputStream failing = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("simulated disk failure");
            }
        };
        doAnswer(invocation -> realStorage.store(failing, invocation.getArgument(1), invocation.getArgument(2)))
                .when(storage).store(any(), eq(BROKEN), any());
    }

    @Test
    void singleUploadReturns500() throws Exception {
        HttpResponse<String> response = post("/api/files",
                new Multipart().file("file", BROKEN, "application/pdf", TestFiles.pdf(100)));

        assertEquals(500, response.statusCode());
        assertEquals("INTERNAL_ERROR", json(response).get("error").asString());
        assertEquals(0, committedCount());
        assertEquals(0, filesIn(uploadDirectory.staging()).size());
    }

    @Test
    void batchReportsFailedItemAndSavesTheOthers() throws Exception {
        HttpResponse<String> response = post("/api/files/batch", new Multipart()
                .file("files", "ok1.pdf", "application/pdf", TestFiles.pdf(100))
                .file("files", BROKEN, "application/pdf", TestFiles.pdf(100))
                .file("files", "ok2.png", "image/png", TestFiles.png(100)));

        assertEquals(200, response.statusCode(), response.body());
        JsonNode items = json(response);
        assertEquals("OK", items.get(0).get("status").asString());
        assertEquals("ERROR", items.get(1).get("status").asString());
        assertEquals("INTERNAL_ERROR", items.get(1).get("error").asString());
        assertEquals("OK", items.get(2).get("status").asString());

        assertEquals(2, committedCount());
        assertEquals(0, filesIn(uploadDirectory.staging()).size());
    }
}
