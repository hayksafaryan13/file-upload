package com.example.fileupload.storage;

import java.util.UUID;
import java.util.regex.Pattern;

/** File IDs look like {@code f_1760954400000_7fa3b1}: creation time in epoch millis plus 6 random hex chars. */
public final class FileIds {

    private static final Pattern VALID_ID = Pattern.compile("^f_\\d{13}_[0-9a-f]{6}$");

    private FileIds() {
    }

    public static String newId(long epochMillis) {
        // The first 6 characters of a random UUID are lowercase hex digits.
        return "f_" + epochMillis + "_" + UUID.randomUUID().toString().substring(0, 6);
    }

    /** Checked before an ID is used in any path, so it cannot point outside the upload directory. */
    public static boolean isValid(String id) {
        return id != null && VALID_ID.matcher(id).matches();
    }
}
