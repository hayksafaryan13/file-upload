package com.example.fileupload.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.example.fileupload.config.FilesProperties;
import com.example.fileupload.error.ApiException;
import com.example.fileupload.error.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

class FileValidatorTest {

    private static final int MAX = 2_097_152;

    private final FileValidator validator = validatorAllowing("image/png", "image/jpeg", "application/pdf");

    private static FileValidator validatorAllowing(String... types) {
        return new FileValidator(new FilesProperties(Path.of("uploads"), DataSize.parse("2MB"),
                DataSize.parse("22MB"), 10, List.of(types)));
    }

    private static MockMultipartFile file(String name, String contentType, byte[] bytes) {
        return new MockMultipartFile("file", name, contentType, bytes);
    }

    private ApiException rejected(MockMultipartFile file) {
        return assertThrows(ApiException.class, () -> validator.validate(file));
    }

    @Test
    void acceptsEachSupportedType() {
        assertEquals(FileType.PNG, validator.validate(file("a.png", "image/png", TestFiles.png(100))));
        assertEquals(FileType.JPEG, validator.validate(file("a.jpg", "image/jpeg", TestFiles.jpeg(100))));
        assertEquals(FileType.PDF, validator.validate(file("a.pdf", "application/pdf", TestFiles.pdf(100))));
    }

    @Test
    void emptyFileIsRejectedFirst() {
        ApiException e = rejected(file("a.exe", "application/x-msdownload", new byte[0]));
        assertEquals(ErrorCode.EMPTY_FILE, e.code());
        assertEquals(HttpStatus.BAD_REQUEST, e.status());
    }

    @Test
    void formWithoutChosenFileIsEmpty() {
        assertEquals(ErrorCode.EMPTY_FILE, rejected(file("", "application/octet-stream", new byte[0])).code());
    }

    @Test
    void sizeBoundaryIsInclusive() {
        assertEquals(FileType.PNG, validator.validate(file("a.png", "image/png", TestFiles.png(MAX - 1))));
        assertEquals(FileType.PNG, validator.validate(file("a.png", "image/png", TestFiles.png(MAX))));

        ApiException e = rejected(file("a.png", "image/png", TestFiles.png(MAX + 1)));
        assertEquals(ErrorCode.MAX_SIZE_EXCEEDED, e.code());
        assertEquals(HttpStatus.CONTENT_TOO_LARGE, e.status());
        assertEquals(Map.of("limitBytes", (long) MAX), e.details());
        assertEquals("File too large. Max 2097152 bytes.", e.getMessage());
    }

    @Test
    void sizeIsCheckedBeforeType() {
        byte[] bigText = new byte[MAX + 1];
        assertEquals(ErrorCode.MAX_SIZE_EXCEEDED, rejected(file("a.txt", "text/plain", bigText)).code());
    }

    @Test
    void textNamedPdfIsRejected() {
        byte[] text = "just some text".getBytes(StandardCharsets.UTF_8);
        ApiException e = rejected(file("report.pdf", "application/pdf", text));
        assertEquals(ErrorCode.UNSUPPORTED_TYPE, e.code());
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, e.status());
        assertEquals("Allowed types: image/png, image/jpeg, application/pdf", e.getMessage());
    }

    @Test
    void jpegDeclaredAsPngIsRejected() {
        assertEquals(ErrorCode.UNSUPPORTED_TYPE, rejected(file("a.png", "image/png", TestFiles.jpeg(100))).code());
    }

    @Test
    void missingOrGenericDeclaredTypeUsesDetectedType() {
        assertEquals(FileType.PDF, validator.validate(file("report.pdf", null, TestFiles.pdf(100))));
        assertEquals(FileType.PDF, validator.validate(file("report.pdf", "", TestFiles.pdf(100))));
        assertEquals(FileType.PDF, validator.validate(file("report.pdf", "application/octet-stream", TestFiles.pdf(100))));
    }

    @Test
    void declaredTypeIsComparedLeniently() {
        assertEquals(FileType.PDF, validator.validate(file("a.pdf", "APPLICATION/PDF; name=a.pdf", TestFiles.pdf(100))));
        assertEquals(FileType.JPEG, validator.validate(file("a.jpg", "image/jpg", TestFiles.jpeg(100))));
        assertEquals(FileType.JPEG, validator.validate(file("a.jpg", "image/pjpeg", TestFiles.jpeg(100))));
    }

    @Test
    void detectedTypeMustBeInAllowlist() {
        FileValidator pngOnly = validatorAllowing("image/png");
        ApiException e = assertThrows(ApiException.class,
                () -> pngOnly.validate(file("a.pdf", "application/pdf", TestFiles.pdf(100))));
        assertEquals(ErrorCode.UNSUPPORTED_TYPE, e.code());
        assertEquals("Allowed types: image/png", e.getMessage());
    }

    @Test
    void unreadableUploadIsInternalError() {
        MockMultipartFile broken = new MockMultipartFile("file", "a.png", "image/png", TestFiles.png(100)) {
            @Override
            public InputStream getInputStream() throws IOException {
                throw new IOException("disk gone");
            }
        };
        assertEquals(ErrorCode.INTERNAL_ERROR, rejected(broken).code());
    }

    @Test
    void normalizesDeclaredType() {
        assertEquals("", FileValidator.normalizeDeclaredType(null));
        assertEquals("image/png", FileValidator.normalizeDeclaredType(" Image/PNG ;x=y"));
    }
}
