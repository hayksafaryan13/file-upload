package com.example.fileupload.validation;

import java.util.Arrays;

/** Builds fixture files of an exact size that start with a real file signature. */
public final class TestFiles {

    private TestFiles() {
    }

    public static byte[] png(int size) {
        return withHeader(size, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A);
    }

    public static byte[] jpeg(int size) {
        return withHeader(size, 0xFF, 0xD8, 0xFF);
    }

    public static byte[] pdf(int size) {
        return withHeader(size, '%', 'P', 'D', 'F', '-');
    }

    private static byte[] withHeader(int size, int... header) {
        byte[] bytes = new byte[size];
        Arrays.fill(bytes, (byte) 'x');
        for (int i = 0; i < header.length && i < size; i++) {
            bytes[i] = (byte) header[i];
        }
        return bytes;
    }
}
