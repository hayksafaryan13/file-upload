package com.example.fileupload.storage;

/** Cleans client-supplied filenames. They are only shown to users, never used as paths on disk. */
public final class Filenames {

    private static final String FALLBACK = "file";

    private Filenames() {
    }

    /** Keeps the part after the last / or \, drops control characters, and falls back to "file". */
    public static String sanitize(String original) {
        if (original == null) {
            return FALLBACK;
        }
        int lastSeparator = Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\'));
        String name = original.substring(lastSeparator + 1);

        StringBuilder result = new StringBuilder(name.length());
        name.codePoints()
                .filter(c -> !Character.isISOControl(c))
                .forEach(result::appendCodePoint);
        return result.toString().isBlank() ? FALLBACK : result.toString();
    }
}
