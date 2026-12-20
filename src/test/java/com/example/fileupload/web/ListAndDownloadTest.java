package com.example.fileupload.web;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.fileupload.storage.FileMetadata;
import com.example.fileupload.validation.TestFiles;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** GET /api/files and GET /api/files/{id} (FR-03, FR-04, S-01, S-02, S-03, S-06). */
class ListAndDownloadTest extends HttpTestBase {

    private JsonNode upload(String filename, String contentType, byte[] content) throws Exception {
        HttpResponse<String> response = post("/api/files", new Multipart().file("file", filename, contentType, content));
        assertEquals(201, response.statusCode(), response.body());
        return json(response);
    }

    /** Writes a committed record directly to disk, with or without its bytes. */
    private void seed(FileMetadata metadata, boolean withBytes) throws Exception {
        Files.write(uploadDir.resolve(metadata.id() + ".json"), jsonMapper.writeValueAsBytes(metadata));
        if (withBytes) {
            Files.write(uploadDir.resolve(metadata.id()), TestFiles.pdf((int) metadata.size()));
        }
    }

    private static FileMetadata record(String id, long millis) {
        return new FileMetadata(id, id + ".pdf", "application/pdf", 10, Instant.ofEpochMilli(millis));
    }

    private HttpResponse<byte[]> downloadByUrl(String downloadUrl) throws Exception {
        // downloadUrl already contains the context path.
        return getBytes(downloadUrl.substring(CONTEXT.length()));
    }

    @Test
    void emptyStorageReturnsEmptyArray() throws Exception {
        HttpResponse<String> response = get("/api/files");
        assertEquals(200, response.statusCode());
        assertEquals("[]", response.body());
    }

    @Test
    void listIsNewestFirstThenIdAscending() throws Exception {
        seed(record("f_1700000000000_aaaaaa", 1_700_000_000_000L), true);
        seed(record("f_1800000000000_cccccc", 1_800_000_000_000L), true);
        seed(record("f_1800000000000_bbbbbb", 1_800_000_000_000L), true);
        // Leftovers that must stay hidden: bytes without sidecar and a staging file.
        Files.writeString(uploadDir.resolve("f_1900000000000_dddddd"), "uncommitted");
        Files.writeString(uploadDir.resolve(".staging").resolve("upload-1.tmp"), "partial");

        HttpResponse<String> response = get("/api/files");
        assertEquals(200, response.statusCode());
        JsonNode list = json(response);
        List<String> ids = list.valueStream().map(n -> n.get("id").asString()).toList();
        assertEquals(List.of("f_1800000000000_bbbbbb", "f_1800000000000_cccccc", "f_1700000000000_aaaaaa"), ids);

        JsonNode first = list.get(0);
        assertEquals(List.of("createdAt", "filename", "id", "size"), first.propertyNames().stream().sorted().toList());
        assertEquals("2027-01-15T08:00:00Z", first.get("createdAt").asString());
        assertEquals(10, first.get("size").asLong());
    }

    @Test
    void uploadedFilesDownloadWithOriginalBytes() throws Exception {
        record Case(String name, String type, byte[] bytes) {
        }
        for (Case c : List.of(new Case("a.png", "image/png", TestFiles.png(5000)),
                new Case("b.jpg", "image/jpeg", TestFiles.jpeg(6000)),
                new Case("report.pdf", "application/pdf", TestFiles.pdf(7000)))) {
            JsonNode meta = upload(c.name(), c.type(), c.bytes());

            HttpResponse<byte[]> download = downloadByUrl(meta.get("downloadUrl").asString());
            assertEquals(200, download.statusCode());
            assertArrayEquals(c.bytes(), download.body());
            assertEquals(c.type(), download.headers().firstValue("Content-Type").orElseThrow());
            assertEquals(String.valueOf(c.bytes().length), download.headers().firstValue("Content-Length").orElseThrow());
            assertTrue(download.headers().firstValue("Content-Disposition").orElseThrow().startsWith("attachment;"));
        }
        assertEquals(3, json(get("/api/files")).size());
    }

    @Test
    void unicodeFilenameIsEncodedSafely() throws Exception {
        JsonNode meta = upload("my résumé 2025.pdf", "application/pdf", TestFiles.pdf(100));
        assertEquals("my résumé 2025.pdf", meta.get("filename").asString());

        String disposition = downloadByUrl(meta.get("downloadUrl").asString())
                .headers().firstValue("Content-Disposition").orElseThrow();
        assertEquals("attachment; filename=\"my resume 2025.pdf\"; filename*=UTF-8''my%20r%C3%A9sum%C3%A9%202025.pdf",
                disposition);
    }

    @Test
    void controlCharactersAndQuotesCannotBreakHeaders() throws Exception {
        JsonNode meta = upload("a\tb\u0001\u001b\".pdf", "application/pdf", TestFiles.pdf(100));
        assertEquals("ab\".pdf", meta.get("filename").asString());

        HttpResponse<byte[]> download = downloadByUrl(meta.get("downloadUrl").asString());
        List<String> dispositions = download.headers().allValues("Content-Disposition");
        assertEquals(1, dispositions.size());
        assertEquals("attachment; filename=\"ab\\\".pdf\"; filename*=UTF-8''ab%22.pdf", dispositions.getFirst());
    }

    @Test
    void unknownAndMalformedIdsReturn404() throws Exception {
        for (String id : List.of("f_1760954400000_000000", "not-an-id", "f_1760954400000_ABCDEF",
                "f_1760954400000_000000.json", ".staging")) {
            HttpResponse<String> response = get("/api/files/" + id);
            assertEquals(404, response.statusCode(), id);
            assertEquals("NOT_FOUND", json(response).get("error").asString());
        }
    }

    @Test
    void traversalShapedUrlsAreDenied() throws Exception {
        for (String path : List.of("/api/files/..%2F..%2Fsecret", "/api/files/%2e%2e%2f%2e%2e%2fsecret",
                "/api/files/..%5C..%5Csecret")) {
            int status = get(path).statusCode();
            assertTrue(status == 400 || status == 404, path + " -> " + status);
        }
    }

    @Test
    void committedRecordWithMissingBytesIs500() throws Exception {
        seed(record("f_1760954400000_abcdef", 1_760_954_400_000L), false);

        HttpResponse<String> response = get("/api/files/f_1760954400000_abcdef");
        assertEquals(500, response.statusCode());
        assertEquals("INTERNAL_ERROR", json(response).get("error").asString());
        assertFalse(response.body().contains("NoSuchFile"));
    }
}
