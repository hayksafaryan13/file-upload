package com.example.fileupload.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.fileupload.validation.TestFiles;
import java.io.OutputStream;
import java.net.Socket;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Parser-level behaviour with the default limits, over real HTTP (NFR-04, NFR-10, U-04, U-05, U-08). */
class ParserHttpTest extends HttpTestBase {

    private static final int MAX = 2_097_152;

    private void assertInvalidRequest(HttpResponse<String> response, int status) {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals("INVALID_REQUEST", json(response).get("error").asString());
    }

    @Test
    void malformedBoundaryIsInvalidRequest() throws Exception {
        byte[] body = new Multipart().file("file", "a.pdf", "application/pdf", TestFiles.pdf(100)).build();

        // Header announces a boundary that never appears in the body.
        assertInvalidRequest(post("/api/files", "multipart/form-data; boundary=does-not-match", body), 400);
        // No boundary parameter at all.
        assertInvalidRequest(post("/api/files", "multipart/form-data", body), 400);
        assertEquals(0, committedCount());
    }

    @Test
    void truncatedBodyIsInvalidRequest() throws Exception {
        Multipart multipart = new Multipart().file("file", "a.pdf", "application/pdf", TestFiles.pdf(100));
        byte[] full = multipart.build();
        byte[] withoutEnd = java.util.Arrays.copyOf(full, full.length - 20);

        assertInvalidRequest(post("/api/files", multipart.contentType(), withoutEnd), 400);
        assertEquals(0, committedCount());
    }

    @Test
    void nonMultipartRequestsAre415() throws Exception {
        byte[] body = "file=abc".getBytes(StandardCharsets.UTF_8);
        assertInvalidRequest(post("/api/files", "application/x-www-form-urlencoded", body), 415);
        assertInvalidRequest(post("/api/files/batch", "text/plain", body), 415);
        assertEquals(0, committedCount());
    }

    @Test
    void tenMaximumSizeFilesInOneBatch() throws Exception {
        Multipart body = new Multipart();
        for (int i = 0; i < 10; i++) {
            body.file("files", "max" + i + ".png", "image/png", TestFiles.png(MAX));
        }
        HttpResponse<String> response = post("/api/files/batch", body);

        assertEquals(200, response.statusCode(), response.body());
        JsonNode items = json(response);
        assertEquals(10, items.size());
        for (JsonNode item : items) {
            assertEquals("OK", item.get("status").asString());
            assertEquals(MAX, item.get("meta").get("size").asLong());
        }
        assertEquals(10, committedCount());
    }

    @Test
    void elevenSmallFilesAreRejectedByOurOwnCountCheck() throws Exception {
        Multipart body = new Multipart();
        for (int i = 0; i < 11; i++) {
            body.file("files", "f" + i + ".png", "image/png", TestFiles.png(100));
        }
        HttpResponse<String> response = post("/api/files/batch", body);

        assertInvalidRequest(response, 400);
        // Our batch check answered, not Tomcat's part-count limit.
        assertEquals("Send between 1 and 10 'files' parts.", json(response).get("message").asString());
        assertEquals(0, committedCount());
    }

    @Test
    void abortedUploadLeavesNoRecordAndRetrySucceeds() throws Exception {
        Multipart multipart = new Multipart().file("file", "report.pdf", "application/pdf", TestFiles.pdf(500_000));
        byte[] body = multipart.build();

        try (Socket socket = new Socket("localhost", port)) {
            OutputStream out = socket.getOutputStream();
            String headers = "POST " + CONTEXT + "/api/files HTTP/1.1\r\n"
                    + "Host: localhost:" + port + "\r\n"
                    + "Content-Type: " + multipart.contentType() + "\r\n"
                    + "Content-Length: " + body.length + "\r\n\r\n";
            out.write(headers.getBytes(StandardCharsets.US_ASCII));
            out.write(body, 0, body.length / 2);
            out.flush();
        } // Closing the socket here aborts the upload halfway.

        assertEquals("[]", get("/api/files").body());

        HttpResponse<String> retry = post("/api/files", multipart);
        assertEquals(201, retry.statusCode(), retry.body());
        String id = json(retry).get("id").asString();

        List<String> ids = json(get("/api/files")).valueStream().map(n -> n.get("id").asString()).toList();
        assertEquals(List.of(id), ids);
        List<String> names = filesIn(uploadDir).stream().map(p -> p.getFileName().toString()).sorted().toList();
        assertEquals(List.of(".staging", id, id + ".json"), names);
        assertTrue(filesIn(uploadDir.resolve(".staging")).isEmpty());
    }
}
