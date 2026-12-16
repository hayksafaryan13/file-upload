package com.example.fileupload.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.fileupload.storage.FileIds;
import com.example.fileupload.validation.TestFiles;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** POST /api/files/batch (FR-02, U-05, U-06). */
class BatchUploadTest extends HttpTestBase {

    private static final int MAX = 2_097_152;

    private HttpResponse<String> batch(Multipart body) throws Exception {
        return post("/api/files/batch", body);
    }

    private static List<String> fieldNames(JsonNode node) {
        return node.propertyNames().stream().sorted().toList();
    }

    @Test
    void acceptsOneFile() throws Exception {
        HttpResponse<String> response = batch(new Multipart().file("files", "a.png", "image/png", TestFiles.png(1024)));

        assertEquals(200, response.statusCode(), response.body());
        JsonNode items = json(response);
        assertEquals(1, items.size());
        JsonNode item = items.get(0);
        assertEquals(List.of("filename", "meta", "status"), fieldNames(item));
        assertEquals("a.png", item.get("filename").asString());
        assertEquals("OK", item.get("status").asString());

        JsonNode meta = item.get("meta");
        assertEquals(List.of("contentType", "createdAt", "downloadUrl", "filename", "id", "size"), fieldNames(meta));
        String id = meta.get("id").asString();
        assertTrue(FileIds.isValid(id));
        assertEquals("image/png", meta.get("contentType").asString());
        assertEquals(1024, meta.get("size").asLong());
        assertEquals(CONTEXT + "/api/files/" + id, meta.get("downloadUrl").asString());
        assertEquals(1, committedCount());
    }

    @Test
    void mixedBatchSavesOnlyValidFilesInOrder() throws Exception {
        byte[] exe = "MZ not allowed".getBytes(StandardCharsets.UTF_8);
        HttpResponse<String> response = batch(new Multipart()
                .file("files", "a.png", "image/png", TestFiles.png(1024))
                .file("files", "big.pdf", "application/pdf", TestFiles.pdf(MAX + 1))
                .file("files", "empty.png", "image/png", new byte[0])
                .file("files", "b.exe", "application/octet-stream", exe)
                .file("files", "c.pdf", "application/pdf", TestFiles.pdf(2048)));

        assertEquals(200, response.statusCode(), response.body());
        JsonNode items = json(response);
        assertEquals(5, items.size());

        assertEquals("a.png", items.get(0).get("filename").asString());
        assertEquals("OK", items.get(0).get("status").asString());

        assertEquals("big.pdf", items.get(1).get("filename").asString());
        assertEquals("ERROR", items.get(1).get("status").asString());
        assertEquals("MAX_SIZE_EXCEEDED", items.get(1).get("error").asString());
        assertEquals("File too large. Max 2097152 bytes.", items.get(1).get("message").asString());
        assertEquals(MAX, items.get(1).get("details").get("limitBytes").asLong());

        assertEquals("EMPTY_FILE", items.get(2).get("error").asString());

        JsonNode unsupported = items.get(3);
        assertEquals(List.of("error", "filename", "message", "status"), fieldNames(unsupported));
        assertEquals("b.exe", unsupported.get("filename").asString());
        assertEquals("UNSUPPORTED_TYPE", unsupported.get("error").asString());
        assertEquals("Allowed types: image/png, image/jpeg, application/pdf", unsupported.get("message").asString());

        assertEquals("c.pdf", items.get(4).get("filename").asString());
        assertEquals("OK", items.get(4).get("status").asString());

        assertEquals(2, committedCount());
    }

    @Test
    void allInvalidBatchStillReturns200() throws Exception {
        HttpResponse<String> response = batch(new Multipart()
                .file("files", "empty.pdf", "application/pdf", new byte[0])
                .file("files", "fake.png", "image/png", TestFiles.pdf(100)));

        assertEquals(200, response.statusCode(), response.body());
        JsonNode items = json(response);
        assertEquals("EMPTY_FILE", items.get(0).get("error").asString());
        assertEquals("UNSUPPORTED_TYPE", items.get(1).get("error").asString());
        assertEquals(0, committedCount());
    }

    @Test
    void acceptsTenFiles() throws Exception {
        Multipart body = new Multipart();
        for (int i = 0; i < 10; i++) {
            body.file("files", "f" + i + ".png", "image/png", TestFiles.png(100));
        }
        HttpResponse<String> response = batch(body);
        assertEquals(200, response.statusCode(), response.body());
        assertEquals(10, json(response).size());
        assertEquals(10, committedCount());
    }

    @Test
    void wrongRequestShapesAreRejectedBeforeSaving() throws Exception {
        byte[] png = TestFiles.png(100);
        List<Multipart> badRequests = List.of(
                new Multipart(),
                new Multipart().file("file", "a.png", "image/png", png),
                new Multipart().file("files", "a.png", "image/png", png).field("note", "x"),
                new Multipart().file("files", "a.png", "image/png", png).file("other", "b.png", "image/png", png));
        for (Multipart request : badRequests) {
            HttpResponse<String> response = batch(request);
            assertEquals(400, response.statusCode(), response.body());
            assertEquals("INVALID_REQUEST", json(response).get("error").asString());
        }
        assertEquals(0, committedCount());
    }
}
