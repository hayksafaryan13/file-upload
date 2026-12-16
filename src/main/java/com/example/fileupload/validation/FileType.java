package com.example.fileupload.validation;

import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;

/** The file types the service can recognise from their bytes. */
public enum FileType {

    PNG("image/png"),
    JPEG("image/jpeg"),
    PDF("application/pdf");

    private final String mimeType;

    FileType(String mimeType) {
        this.mimeType = mimeType;
    }

    public String mimeType() {
        return mimeType;
    }

    public static String supportedMimeTypes() {
        return Arrays.stream(values()).map(FileType::mimeType).collect(Collectors.joining(", "));
    }

    public static Optional<FileType> fromMimeType(String mimeType) {
        for (FileType type : values()) {
            if (type.mimeType.equals(mimeType)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
