package com.example.fileupload.web;

import com.example.fileupload.error.ApiException;
import com.example.fileupload.storage.FileMetadata;
import com.example.fileupload.storage.FileStorage;
import com.example.fileupload.validation.FileType;
import com.example.fileupload.validation.FileValidator;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Collection;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private static final Logger log = LoggerFactory.getLogger(FileController.class);

    static final String SINGLE_PART = "file";

    private final FileValidator validator;
    private final FileStorage storage;

    public FileController(FileValidator validator, FileStorage storage) {
        this.validator = validator;
        this.storage = storage;
    }

    /** FR-01: upload exactly one {@code file} part. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FileResponse> upload(MultipartHttpServletRequest request) {
        List<MultipartFile> files = fileParts(request, SINGLE_PART);
        if (files.size() != 1) {
            throw ApiException.invalidRequest("Send exactly one 'file' part.");
        }
        FileResponse saved = save(files.getFirst(), request);
        return ResponseEntity.created(URI.create(saved.downloadUrl())).body(saved);
    }

    /**
     * Returns the files sent under {@code partName}, in request order (FR-05).
     * Any other part, including plain text fields, makes the whole request invalid.
     */
    private static List<MultipartFile> fileParts(MultipartHttpServletRequest request, String partName) {
        Collection<Part> parts;
        try {
            parts = request.getParts();
        } catch (IOException | ServletException e) {
            throw new MultipartException("Could not read multipart request", e);
        }
        List<MultipartFile> files = request.getFiles(partName);
        boolean onlyExpectedFiles = parts.size() == files.size()
                && parts.stream().allMatch(part -> partName.equals(part.getName()));
        if (!onlyExpectedFiles) {
            throw ApiException.invalidRequest("Only '" + partName + "' file parts are allowed.");
        }
        return files;
    }

    /** Validates and stores one file. Throws {@link ApiException} if the file is rejected or cannot be saved. */
    private FileResponse save(MultipartFile file, HttpServletRequest request) {
        FileType type = validator.validate(file);
        FileMetadata metadata;
        try (InputStream content = file.getInputStream()) {
            metadata = storage.store(content, file.getOriginalFilename(), type.mimeType());
        } catch (IOException e) {
            log.error("Could not read uploaded part '{}': {}", file.getName(), e.toString());
            throw ApiException.internalError(e);
        }
        return FileResponse.from(metadata, request.getContextPath());
    }
}
