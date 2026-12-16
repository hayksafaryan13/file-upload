package com.example.fileupload.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.fileupload.validation.TestFiles;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * If Tomcat's own part-count limit (maxPartCount) is set lower than the batch limit, Tomcat rejects the
 * request while parsing. That is still a wrong request shape: 400 INVALID_REQUEST, never 413.
 */
@TestPropertySource(properties = "server.tomcat.max-part-count=5")
class PartCountLimitHttpTest extends HttpTestBase {

    @Test
    void tomcatPartCountLimitIsInvalidRequest() throws Exception {
        Multipart body = new Multipart();
        for (int i = 0; i < 6; i++) {
            body.file("files", "f" + i + ".png", "image/png", TestFiles.png(100));
        }
        HttpResponse<String> response = post("/api/files/batch", body);

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("INVALID_REQUEST", json(response).get("error").asString());
        assertEquals("Too many parts in request.", json(response).get("message").asString());
        assertEquals(0, committedCount());
    }
}
