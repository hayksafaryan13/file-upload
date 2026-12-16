package com.example.fileupload.web;

import com.example.fileupload.error.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartHttpServletRequest;

/**
 * Swagger / OpenAPI documentation of {@link FileController} (NFR-09). Only annotations live here;
 * the request mappings and the logic are in the controller.
 */
@Tag(name = "Files", description = "Upload, list and download files")
interface FileApi {

    /** The multipart form of POST /api/files, only used to describe the request in Swagger. */
    @Schema(name = "SingleUploadForm")
    record SingleUploadForm(
            @Schema(description = "The file to upload (PNG, JPEG or PDF).", type = "string", format = "binary",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String file) {
    }

    /** The multipart form of POST /api/files/batch, only used to describe the request in Swagger. */
    @Schema(name = "BatchUploadForm")
    record BatchUploadForm(
            @ArraySchema(arraySchema = @Schema(description = "Repeat this field once per file (1 to 10 by default).",
                    requiredMode = Schema.RequiredMode.REQUIRED),
                    schema = @Schema(type = "string", format = "binary"), minItems = 1)
            List<String> files) {
    }

    @Operation(summary = "Upload one file",
            description = "Send exactly one multipart part named `file`. The type is detected from the bytes.",
            requestBody = @RequestBody(required = true, content = @Content(mediaType = "multipart/form-data",
                    schema = @Schema(implementation = SingleUploadForm.class))))
    @ApiResponse(responseCode = "201", description = "Saved. `Location` equals `downloadUrl`.",
            headers = @Header(name = "Location", description = "Download URL of the new file"),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = FileResponse.class)))
    @ApiResponse(responseCode = "400", description = "INVALID_REQUEST (wrong or malformed parts) or EMPTY_FILE",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "413", description = "MAX_SIZE_EXCEEDED (file or request limit)",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "415",
            description = "UNSUPPORTED_TYPE (file type), or INVALID_REQUEST when the request is not multipart",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    ResponseEntity<FileResponse> upload(@Parameter(hidden = true) MultipartHttpServletRequest request);

    @Operation(summary = "Upload several files",
            description = "Repeat the multipart part `files`. Each file is validated and saved on its own; "
                    + "the response has one result per file, in request order.",
            requestBody = @RequestBody(required = true, content = @Content(mediaType = "multipart/form-data",
                    schema = @Schema(implementation = BatchUploadForm.class))))
    @ApiResponse(responseCode = "200", description = "One result per file, even if every file failed.",
            content = @Content(mediaType = "application/json",
                    array = @ArraySchema(schema = @Schema(implementation = BatchItem.class))))
    @ApiResponse(responseCode = "400", description = "INVALID_REQUEST (wrong parts, too many files, malformed body)",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "413", description = "MAX_SIZE_EXCEEDED with details.scope = REQUEST",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "415", description = "INVALID_REQUEST when the request is not multipart",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    List<BatchItem> uploadBatch(@Parameter(hidden = true) MultipartHttpServletRequest request);

    @Operation(summary = "List saved files", description = "Newest first, then by ID. `[]` when empty.")
    @ApiResponse(responseCode = "200", description = "All saved files",
            content = @Content(mediaType = "application/json",
                    array = @ArraySchema(schema = @Schema(implementation = FileSummary.class))))
    @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    List<FileSummary> list();

    @Operation(summary = "Download a file", description = "Returns the original bytes as an attachment.")
    @ApiResponse(responseCode = "200", description = "The file bytes with the detected Content-Type",
            headers = @Header(name = "Content-Disposition", description = "attachment; filename=...; filename*=UTF-8''..."),
            content = @Content(mediaType = "application/octet-stream",
                    schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "404", description = "NOT_FOUND (unknown or invalid ID)",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR (record exists but bytes are missing)",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    ResponseEntity<InputStreamResource> download(
            @Parameter(description = "File ID, e.g. f_1760954400000_7fa3b1") String id);
}
