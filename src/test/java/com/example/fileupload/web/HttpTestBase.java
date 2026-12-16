package com.example.fileupload.web;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the whole application on a random port under the /file-upload context and talks to it over real HTTP.
 * Every test class gets its own application and its own temporary upload directory.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.servlet.context-path=/file-upload")
@DirtiesContext
abstract class HttpTestBase {

    static final String CONTEXT = "/file-upload";

    @TempDir
    static Path uploadDir;

    @DynamicPropertySource
    static void uploadDir(DynamicPropertyRegistry registry) {
        registry.add("files.upload-dir", () -> uploadDir.toString());
    }

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper jsonMapper;

    final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @BeforeEach
    void emptyUploadDir() throws IOException {
        for (Path path : filesIn(uploadDir)) {
            if (Files.isRegularFile(path)) {
                Files.delete(path);
            }
        }
    }

    URI url(String path) {
        return URI.create("http://localhost:" + port + CONTEXT + path);
    }

    HttpResponse<String> post(String path, Multipart body) throws IOException, InterruptedException {
        return post(path, body.contentType(), body.build());
    }

    HttpResponse<String> post(String path, String contentType, byte[] body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(url(path))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(url(path)).build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<byte[]> getBytes(String path) throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(url(path)).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    JsonNode json(HttpResponse<String> response) {
        return jsonMapper.readTree(response.body());
    }

    /** Number of committed records (sidecar files) in the upload directory. */
    long committedCount() throws IOException {
        return filesIn(uploadDir).stream().filter(p -> p.getFileName().toString().endsWith(".json")).count();
    }

    static List<Path> filesIn(Path dir) throws IOException {
        try (Stream<Path> paths = Files.list(dir)) {
            return paths.toList();
        }
    }
}
