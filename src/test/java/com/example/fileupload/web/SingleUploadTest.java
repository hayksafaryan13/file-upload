package com.example.fileupload.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.fileupload.storage.FileIds;
import com.example.fileupload.validation.TestFiles;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** POST /api/files (FR-01, FR-05, U-01 to U-04). */
class SingleUploadTest extends HttpTestBase {

    private static final int MAX = 2_097_152;

    private HttpResponse<String> upload(String filename, String contentType, byte[] content) throws Exception {
        return post("/api/files", new Multipart().file("file", filename, contentType, content));
    }

    private void assertError(HttpResponse<String> response, int status, String code) {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals(code, json(response).get("error").asString());
    }

    @Test
    void uploadsPngJpegAndPdf() throws Exception {
        record Case(String name, String type, byte[] bytes) {
        }
        for (Case c : List.of(new Case("a.png", "image/png", TestFiles.png(1024)),
                new Case("b.jpg", "image/jpeg", TestFiles.jpeg(2048)),
                new Case("report.pdf", "application/pdf", TestFiles.pdf(4096)))) {
            HttpResponse<String> response = upload(c.name(), c.type(), c.bytes());

            assertEquals(201, response.statusCode(), response.body());
            JsonNode body = json(response);
            String id = body.get("id").asString();
            assertTrue(FileIds.isValid(id), id);
            assertEquals(c.name(), body.get("filename").asString());
            assertEquals(c.type(), body.get("contentType").asString());
            assertEquals(c.bytes().length, body.get("size").asLong());
            assertEquals(CONTEXT + "/api/files/" + id, body.get("downloadUrl").asString());
            assertEquals(body.get("downloadUrl").asString(), response.headers().firstValue("Location").orElseThrow());

            String createdAt = body.get("createdAt").asString();
            assertTrue(createdAt.endsWith("Z"), createdAt);
            assertEquals(Long.parseLong(id.split("_")[1]), Instant.parse(createdAt).toEpochMilli());
        }
        assertEquals(3, committedCount());
    }

    @Test
    void sizeBoundaryIsInclusive() throws Exception {
        assertEquals(201, upload("a.png", "image/png", TestFiles.png(MAX - 1)).statusCode());
        assertEquals(201, upload("b.png", "image/png", TestFiles.png(MAX)).statusCode());

        HttpResponse<String> tooLarge = upload("c.png", "image/png", TestFiles.png(MAX + 1));
        assertError(tooLarge, 413, "MAX_SIZE_EXCEEDED");
        assertEquals("File too large. Max 2097152 bytes.", json(tooLarge).get("message").asString());
        assertEquals(MAX, json(tooLarge).get("details").get("limitBytes").asLong());
        assertFalse(json(tooLarge).get("details").has("scope"));
        assertEquals(2, committedCount());
    }

    @Test
    void emptyFileIsRejected() throws Exception {
        assertError(upload("empty.pdf", "application/pdf", new byte[0]), 400, "EMPTY_FILE");
        // What a browser sends when the form is submitted without choosing a file.
        assertError(upload("", "application/octet-stream", new byte[0]), 400, "EMPTY_FILE");
        assertEquals(0, committedCount());
    }

    @Test
    void spoofedTypesAreRejected() throws Exception {
        byte[] text = "this is not a pdf".getBytes(StandardCharsets.UTF_8);
        HttpResponse<String> textAsPdf = upload("report.pdf", "application/pdf", text);
        assertError(textAsPdf, 415, "UNSUPPORTED_TYPE");
        assertEquals("Allowed types: image/png, image/jpeg, application/pdf", json(textAsPdf).get("message").asString());

        assertError(upload("photo.png", "image/png", TestFiles.jpeg(100)), 415, "UNSUPPORTED_TYPE");
        assertEquals(0, committedCount());
    }

    @Test
    void missingOrGenericTypeUsesDetectedType() throws Exception {
        HttpResponse<String> noType = upload("report.pdf", null, TestFiles.pdf(100));
        assertEquals(201, noType.statusCode(), noType.body());
        assertEquals("application/pdf", json(noType).get("contentType").asString());

        HttpResponse<String> generic = upload("report.pdf", "application/octet-stream", TestFiles.pdf(100));
        assertEquals(201, generic.statusCode(), generic.body());
        assertEquals("application/pdf", json(generic).get("contentType").asString());
    }

    @Test
    void wrongRequestShapesAreRejected() throws Exception {
        byte[] pdf = TestFiles.pdf(100);
        List<Multipart> badRequests = List.of(
                new Multipart(),                                                    // no parts
                new Multipart().field("file", "not a file"),                       // text instead of file
                new Multipart().file("files", "a.pdf", "application/pdf", pdf),    // wrong part name
                new Multipart().file("file", "a.pdf", "application/pdf", pdf)
                        .field("comment", "hello"),                                // unexpected text field
                new Multipart().file("file", "a.pdf", "application/pdf", pdf)
                        .file("file", "b.pdf", "application/pdf", pdf));           // duplicate file part
        for (Multipart request : badRequests) {
            assertError(post("/api/files", request), 400, "INVALID_REQUEST");
        }
        assertEquals(0, committedCount());
    }

    @Test
    void nonMultipartRequestIsRejected() throws Exception {
        HttpResponse<String> response = post("/api/files", "application/json", "{}".getBytes(StandardCharsets.UTF_8));
        assertError(response, 415, "INVALID_REQUEST");
        assertEquals(0, committedCount());
    }

    @Test
    void pathLikeFilenameIsOnlyDisplayData() throws Exception {
        HttpResponse<String> response = upload("../../evil/report.pdf", "application/pdf", TestFiles.pdf(100));
        assertEquals(201, response.statusCode(), response.body());
        JsonNode body = json(response);
        assertEquals("report.pdf", body.get("filename").asString());

        String id = body.get("id").asString();
        List<String> names = filesIn(uploadDir).stream().map(p -> p.getFileName().toString()).sorted().toList();
        assertEquals(List.of(".staging", id, id + ".json"), names);
    }
}
