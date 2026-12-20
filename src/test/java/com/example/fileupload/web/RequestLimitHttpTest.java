package com.example.fileupload.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.fileupload.validation.TestFiles;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * U-07: a 3 MB request ceiling with two valid 2 MiB files. The parser rejects the request as a whole.
 * maxSwallowSize=-1 lets Tomcat read the rest of the body so the client receives the JSON response
 * (on external Tomcat this is a connector setting, see README).
 */
@TestPropertySource(properties = {"files.max-request-size=3MB", "server.tomcat.max-swallow-size=-1"})
class RequestLimitHttpTest extends HttpTestBase {

    @Test
    void requestOverCeilingIs413WithRequestScope() throws Exception {
        HttpResponse<String> response = post("/api/files/batch", new Multipart()
                .file("files", "a.png", "image/png", TestFiles.png(2_097_152))
                .file("files", "b.png", "image/png", TestFiles.png(2_097_152)));

        assertEquals(413, response.statusCode(), response.body());
        JsonNode body = json(response);
        assertEquals("MAX_SIZE_EXCEEDED", body.get("error").asString());
        assertEquals("Request too large. Max 3145728 bytes.", body.get("message").asString());
        assertEquals(3_145_728, body.get("details").get("limitBytes").asLong());
        assertEquals("REQUEST", body.get("details").get("scope").asString());
        assertEquals(0, committedCount());
        assertEquals("[]", get("/api/files").body());
    }

    @Test
    void singleFileUnderCeilingStillWorks() throws Exception {
        HttpResponse<String> response = post("/api/files",
                new Multipart().file("file", "a.png", "image/png", TestFiles.png(2_097_152)));
        assertEquals(201, response.statusCode(), response.body());
    }
}
