package com.example.fileupload.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FileTypeTest {

    @Test
    void detectsSupportedSignatures() {
        assertEquals(Optional.of(FileType.PNG), FileType.detect(TestFiles.png(8)));
        assertEquals(Optional.of(FileType.JPEG), FileType.detect(TestFiles.jpeg(3)));
        assertEquals(Optional.of(FileType.PDF), FileType.detect(TestFiles.pdf(5)));
    }

    @Test
    void rejectsUnknownOrTooShortContent() {
        assertEquals(Optional.empty(), FileType.detect("hello world".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(Optional.empty(), FileType.detect("%PDF".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(Optional.empty(), FileType.detect(new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47}));
        assertEquals(Optional.empty(), FileType.detect(new byte[0]));
    }

    @Test
    void jpegAcceptsCommonAliases() {
        assertTrue(FileType.JPEG.matchesDeclaredType("image/jpeg"));
        assertTrue(FileType.JPEG.matchesDeclaredType("image/jpg"));
        assertTrue(FileType.JPEG.matchesDeclaredType("image/pjpeg"));
        assertFalse(FileType.PNG.matchesDeclaredType("image/jpeg"));
    }

    @Test
    void looksUpByMimeType() {
        assertEquals(Optional.of(FileType.PDF), FileType.fromMimeType("application/pdf"));
        assertEquals(Optional.empty(), FileType.fromMimeType("image/gif"));
        assertEquals("image/png, image/jpeg, application/pdf", FileType.supportedMimeTypes());
    }
}
