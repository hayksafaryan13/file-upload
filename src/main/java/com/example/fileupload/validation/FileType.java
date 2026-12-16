package com.example.fileupload.validation;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** The file types the service can recognise from their first bytes (magic bytes). */
public enum FileType {

    PNG("image/png", Set.of(), new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}),
    JPEG("image/jpeg", Set.of("image/jpg", "image/pjpeg"), new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
    PDF("application/pdf", Set.of(), new byte[] {'%', 'P', 'D', 'F', '-'});

    /** The longest signature, i.e. how many bytes detection needs. */
    public static final int HEADER_LENGTH = 8;

    private final String mimeType;
    private final Set<String> aliases;
    private final byte[] signature;

    FileType(String mimeType, Set<String> aliases, byte[] signature) {
        this.mimeType = mimeType;
        this.aliases = aliases;
        this.signature = signature;
    }

    public String mimeType() {
        return mimeType;
    }

    /** True if a client-declared type (already lower case, without parameters) names this type. */
    public boolean matchesDeclaredType(String declared) {
        return mimeType.equals(declared) || aliases.contains(declared);
    }

    /** Detects the type from the first bytes of a file. */
    public static Optional<FileType> detect(byte[] header) {
        for (FileType type : values()) {
            if (header.length >= type.signature.length
                    && Arrays.equals(header, 0, type.signature.length, type.signature, 0, type.signature.length)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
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
