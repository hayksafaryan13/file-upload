package com.example.fileupload.web;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.fileupload.validation.TestFiles;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** NFR-09: the OpenAPI JSON and Swagger UI under the deployment context. */
class OpenApiDocsTest extends HttpTestBase {

    private static final String ERROR_SCHEMA = "#/components/schemas/ApiError";

    private JsonNode docs;

    @BeforeEach
    void loadDocs() throws Exception {
        HttpResponse<String> response = get("/v3/api-docs");
        assertEquals(200, response.statusCode());
        docs = json(response);
    }

    private JsonNode operation(String path, String method) {
        return docs.get("paths").get(path).get(method);
    }

    private static List<String> statusCodes(JsonNode operation) {
        return operation.get("responses").propertyNames().stream().sorted().toList();
    }

    private static String schemaRef(JsonNode response, String mediaType) {
        return response.get("content").get(mediaType).get("schema").get("$ref").asString();
    }

    private JsonNode schema(String name) {
        return docs.get("components").get("schemas").get(name);
    }

    @Test
    void singleUploadDocumentsFileFieldAndErrors() {
        JsonNode upload = operation("/api/files", "post");
        String form = schemaRef(upload.get("requestBody"), "multipart/form-data");
        JsonNode file = docs.at(form.substring(1) + "/properties/file");
        assertEquals("string", file.get("type").asString());
        assertEquals("binary", file.get("format").asString());

        assertEquals(List.of("201", "400", "413", "415", "500"), statusCodes(upload));
        JsonNode created = upload.get("responses").get("201");
        assertEquals("#/components/schemas/FileResponse", schemaRef(created, "application/json"));
        assertTrue(created.get("headers").has("Location"));
        for (String code : List.of("400", "413", "415", "500")) {
            assertEquals(ERROR_SCHEMA, schemaRef(upload.get("responses").get(code), "application/json"));
        }
    }

    @Test
    void batchUploadDocumentsRepeatedFilesField() {
        JsonNode batch = operation("/api/files/batch", "post");
        String form = schemaRef(batch.get("requestBody"), "multipart/form-data");
        JsonNode files = docs.at(form.substring(1) + "/properties/files");
        assertEquals("array", files.get("type").asString());
        assertEquals("binary", files.get("items").get("format").asString());

        assertEquals(List.of("200", "400", "413", "415", "500"), statusCodes(batch));
        JsonNode ok = batch.get("responses").get("200").get("content").get("application/json").get("schema");
        assertEquals("array", ok.get("type").asString());
        assertEquals("#/components/schemas/BatchItem", ok.get("items").get("$ref").asString());
    }

    @Test
    void listAndDownloadAreDocumented() {
        JsonNode list = operation("/api/files", "get");
        assertEquals("#/components/schemas/FileSummary",
                list.get("responses").get("200").get("content").get("application/json")
                        .get("schema").get("items").get("$ref").asString());

        JsonNode download = operation("/api/files/{id}", "get");
        assertEquals(List.of("200", "404", "500"), statusCodes(download));
        JsonNode binary = download.get("responses").get("200").get("content")
                .get("application/octet-stream").get("schema");
        assertEquals("binary", binary.get("format").asString());
        assertEquals(ERROR_SCHEMA, schemaRef(download.get("responses").get("404"), "application/json"));
    }

    @Test
    void schemasListTheSpecErrorCodesAndBatchFields() {
        List<String> codes = schema("ApiError").get("properties").get("error").get("enum")
                .valueStream().map(JsonNode::asString).toList();
        assertEquals(List.of("INVALID_REQUEST", "EMPTY_FILE", "MAX_SIZE_EXCEEDED", "UNSUPPORTED_TYPE",
                "NOT_FOUND", "INTERNAL_ERROR"), codes);
        assertEquals(List.of("details", "error", "filename", "message", "meta", "status"),
                schema("BatchItem").get("properties").propertyNames().stream().sorted().toList());
    }

    @Test
    void swaggerUiIsServedUnderTheContext() throws Exception {
        HttpResponse<String> redirect = get("/swagger-ui.html");
        assertEquals(302, redirect.statusCode());
        String location = redirect.headers().firstValue("Location").orElseThrow();
        assertTrue(location.contains(CONTEXT + "/swagger-ui/index.html"), location);

        HttpResponse<String> page = get("/swagger-ui/index.html");
        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("Swagger UI"));
    }

    /** Swagger UI's Try it out sends Accept: application/octet-stream for the binary download. */
    @Test
    void downloadWorksWithSwaggerAcceptHeader() throws Exception {
        byte[] pdf = TestFiles.pdf(1000);
        HttpResponse<String> uploaded = post("/api/files",
                new Multipart().file("file", "report.pdf", "application/pdf", pdf));
        String id = json(uploaded).get("id").asString();

        HttpRequest request = HttpRequest.newBuilder(url("/api/files/" + id))
                .header("Accept", "application/octet-stream")
                .build();
        HttpResponse<byte[]> download = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, download.statusCode());
        assertEquals("application/pdf", download.headers().firstValue("Content-Type").orElseThrow());
        assertArrayEquals(pdf, download.body());
    }
}
