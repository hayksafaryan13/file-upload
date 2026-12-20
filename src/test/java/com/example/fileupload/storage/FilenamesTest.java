package com.example.fileupload.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FilenamesTest {

    @Test
    void keepsNormalNames() {
        assertEquals("report.pdf", Filenames.sanitize("report.pdf"));
        assertEquals("my résumé 2025.pdf", Filenames.sanitize("my résumé 2025.pdf"));
    }

    @Test
    void keepsOnlyLastPathSegment() {
        assertEquals("passwd", Filenames.sanitize("../../etc/passwd"));
        assertEquals("photo.png", Filenames.sanitize("C:\\Users\\me\\photo.png"));
        assertEquals("x.pdf", Filenames.sanitize("a/b\\c/x.pdf"));
    }

    @Test
    void removesControlCharacters() {
        assertEquals("a.pdfSet-Cookie: x", Filenames.sanitize("a.pdf\r\nSet-Cookie: x"));
        assertEquals("ab.png", Filenames.sanitize("a\u0000b\u007f.png"));
    }

    @Test
    void fallsBackWhenNothingIsLeft() {
        assertEquals("file", Filenames.sanitize(null));
        assertEquals("file", Filenames.sanitize(""));
        assertEquals("file", Filenames.sanitize("dir/"));
        assertEquals("file", Filenames.sanitize("\r\n\t"));
        assertEquals("file", Filenames.sanitize("   "));
    }
}
