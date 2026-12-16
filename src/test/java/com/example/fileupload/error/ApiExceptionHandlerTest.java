package com.example.fileupload.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.fileupload.config.FilesProperties;
import java.nio.file.Path;
import java.util.List;
import org.apache.tomcat.util.http.fileupload.impl.FileCountLimitExceededException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

class ApiExceptionHandlerTest {

    @RestController
    static class ThrowingController {

        @GetMapping("/file-too-large")
        void fileTooLarge() {
            throw ApiException.fileTooLarge(2_097_152);
        }

        @GetMapping("/unsupported")
        void unsupported() {
            throw ApiException.unsupportedType(List.of("image/png", "image/jpeg", "application/pdf"));
        }

        @GetMapping("/parser-size")
        void parserSize() {
            throw new MaxUploadSizeExceededException(-1);
        }

        @GetMapping("/part-count")
        void partCount() {
            // This is how Tomcat's maxPartCount limit reaches Spring.
            throw new MaxUploadSizeExceededException(-1,
                    new IllegalStateException(new FileCountLimitExceededException("attachment", 50)));
        }

        @GetMapping("/malformed")
        void malformed() {
            throw new MultipartException("Failed to parse multipart servlet request");
        }

        @GetMapping("/unexpected")
        void unexpected() {
            throw new IllegalStateException("secret internal detail");
        }

        @PostMapping(path = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        void upload() {
        }
    }

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        FilesProperties properties = new FilesProperties(Path.of("uploads"), DataSize.parse("2MB"),
                DataSize.parse("3MB"), 10, List.of("image/png", "image/jpeg", "application/pdf"));
        mvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(new ApiExceptionHandler(properties))
                .build();
    }

    @Test
    void perFileSizeError() throws Exception {
        mvc.perform(get("/file-too-large"))
                .andExpect(status().is(413))
                .andExpect(content().json("""
                        {"error":"MAX_SIZE_EXCEEDED","message":"File too large. Max 2097152 bytes.",
                         "details":{"limitBytes":2097152}}""", JsonCompareMode.STRICT));
    }

    @Test
    void unsupportedTypeListsAllowedTypes() throws Exception {
        mvc.perform(get("/unsupported"))
                .andExpect(status().is(415))
                .andExpect(content().json("""
                        {"error":"UNSUPPORTED_TYPE","message":"Allowed types: image/png, image/jpeg, application/pdf"}""",
                        JsonCompareMode.STRICT));
    }

    @Test
    void parserSizeErrorReportsRequestLimit() throws Exception {
        mvc.perform(get("/parser-size"))
                .andExpect(status().is(413))
                .andExpect(content().json("""
                        {"error":"MAX_SIZE_EXCEEDED","message":"Request too large. Max 3145728 bytes.",
                         "details":{"limitBytes":3145728,"scope":"REQUEST"}}""", JsonCompareMode.STRICT));
    }

    @Test
    void partCountLimitIsInvalidRequestNotSizeError() throws Exception {
        mvc.perform(get("/part-count"))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error":"INVALID_REQUEST","message":"Too many parts in request."}""", JsonCompareMode.STRICT));
    }

    @Test
    void malformedMultipartIsInvalidRequest() throws Exception {
        mvc.perform(get("/malformed"))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"error\":\"INVALID_REQUEST\"}"));
    }

    @Test
    void nonMultipartRequestIs415InvalidRequest() throws Exception {
        mvc.perform(post("/upload").contentType(MediaType.TEXT_PLAIN).content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().json("{\"error\":\"INVALID_REQUEST\"}"));
    }

    @Test
    void unexpectedErrorIsGeneric500() throws Exception {
        mvc.perform(get("/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().json("""
                        {"error":"INTERNAL_ERROR","message":"Internal server error."}""", JsonCompareMode.STRICT));
    }

    @Test
    void wrongMethodKeepsSpringDefault() throws Exception {
        mvc.perform(get("/upload"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().string(""));
    }
}
