# File Upload Service

A small REST service to upload, list and download files (PNG, JPEG, PDF). Spring Boot 4.1.2 on Java 21,
packaged as `file-upload.war` for an external Tomcat 11. Files are stored on disk, no database.

The full specification is in `docs/File_Upload_Service_Requirements.pdf`.

| Method and path         | What it does                                                    |
|-------------------------|-----------------------------------------------------------------|
| `POST /api/files`       | Upload one file in the multipart part `file`. 201 + metadata.   |
| `POST /api/files/batch` | Upload 1 to 10 files in repeated `files` parts. 200 + results.  |
| `GET /api/files`        | List saved files, newest first.                                 |
| `GET /api/files/{id}`   | Download the original bytes as an attachment.                   |

Errors are JSON, for example
`{"error":"MAX_SIZE_EXCEEDED","message":"File too large. Max 2097152 bytes.","details":{"limitBytes":2097152}}`.
The codes are `INVALID_REQUEST`, `EMPTY_FILE`, `MAX_SIZE_EXCEEDED`, `UNSUPPORTED_TYPE`, `NOT_FOUND` and
`INTERNAL_ERROR`.

## Build

Requirements: JDK 21. Gradle comes with the wrapper.

```
./gradlew clean check bootWar        # Windows: .\gradlew clean check bootWar
```

This runs all tests, writes the coverage report and fails if line coverage is below 80%.

| Output                  | Path                                          |
|-------------------------|-----------------------------------------------|
| WAR                     | `build/libs/file-upload.war`                  |
| JaCoCo HTML report      | `build/reports/jacoco/test/html/index.html`   |
| Test report             | `build/reports/tests/test/index.html`         |

Only the tests: `./gradlew test`. The tests use temporary directories and never touch `/tmp/uploads`.

If Gradle cannot download dependencies because of a certificate error (for example from antivirus HTTPS
scanning on Windows), add `-Djavax.net.ssl.trustStoreType=Windows-ROOT` to the command.

## Deploy to external Tomcat 11

1. Install Tomcat 11.0.x and run it with Java 21 (`JAVA_HOME` must point to a JDK/JRE 21).
2. Apply the connector settings below to `conf/server.xml`.
3. Copy `build/libs/file-upload.war` to `$CATALINA_BASE/webapps/`. Tomcat deploys it under `/file-upload`.
4. Start Tomcat (`bin/startup.sh` or `bin\startup.bat`) and open
   `http://localhost:8080/file-upload/api/files`. An empty storage returns `[]`.

To deploy under a second context (S-08), copy the same WAR as `webapps/file-upload-test.war`. Its
`downloadUrl` and `Location` values then start with `/file-upload-test`.

### Connector settings (`conf/server.xml`)

Add two attributes to the HTTP connector:

```xml
<Connector port="8080" protocol="HTTP/1.1"
           connectionTimeout="20000"
           redirectPort="8443"
           maxSwallowSize="-1"
           maxPartCount="50" />
```

- **`maxSwallowSize="-1"`** (or a value larger than the biggest request you want to reject with a JSON
  error). When the request is over the multipart limit, the service answers 413 before the whole body has
  been read. Tomcat then reads and discards the rest of the body. With the default of 2 MB, Tomcat closes the
  connection instead when more than 2 MB is left, and the client sees a connection reset instead of the JSON
  413 (U-07).
- **`maxPartCount` of at least `files.max-batch-files + 1`** (11 with the default batch limit). With 11
  parts, Tomcat still parses the request, so the service itself can answer an 11-file batch with
  `400 INVALID_REQUEST` (U-05). The Tomcat 11 default is 50, which is enough; set it explicitly so nobody
  lowers it by accident. If Tomcat's limit is hit anyway, the service still answers `400 INVALID_REQUEST`
  ("Too many parts in request."), never 413.

The automated tests run on embedded Tomcat and set the same values there (`server.tomcat.max-swallow-size`,
`server.tomcat.max-part-count`).

## Configuration

Defaults are in `src/main/resources/application.properties`:

| Property                       | Default                                   | Meaning                               |
|--------------------------------|-------------------------------------------|---------------------------------------|
| `files.upload-dir`             | `/tmp/uploads`                            | Where files and metadata are stored   |
| `files.max-file-size`          | `2MB` (2,097,152 bytes, inclusive)        | Per-file limit                        |
| `files.max-request-size`       | `22MB`                                    | Limit for the whole multipart request |
| `files.max-batch-files`        | `10`                                      | Most files in one batch               |
| `files.allowed-content-types`  | `image/png,image/jpeg,application/pdf`    | Allowlist (only these can be detected)|

Sizes use binary units: `2MB` = 2 × 1024 × 1024 bytes.

### Overrides

Highest priority first:

1. JVM system property: `-Dfiles.max-file-size=3MB`
2. Environment variable: `FILES_MAXFILESIZE=4MB`, `FILES_UPLOADDIR=...`
3. External file: `${user.home}/.spring/file-upload.properties` (optional, a missing file is fine)
4. Bundled defaults in the WAR

`user.home` is the home directory of the user that runs Tomcat (for a Windows service, that is the
service account, not your own user).

For Tomcat, put JVM properties and environment variables in `bin/setenv.sh` or `bin\setenv.bat`
(create the file if it does not exist):

```
# bin/setenv.sh
export CATALINA_OPTS="$CATALINA_OPTS -Dfiles.upload-dir=/var/lib/file-upload"
```

```
rem bin\setenv.bat
set "CATALINA_OPTS=%CATALINA_OPTS% -Dfiles.upload-dir=C:\file-upload-data"
```

Example external file (`~/.spring/file-upload.properties`):

```
files.upload-dir=/var/lib/file-upload
files.max-file-size=3MB
```

Use a persistent `files.upload-dir` if files must survive a cleanup of `/tmp`. On Windows `/tmp/uploads`
means `\tmp\uploads` on the drive Tomcat was started from.

The application refuses to start, with a clear log message, when a limit is not positive, the request limit
is not larger than the file limit, the allowlist is empty or contains a type the service cannot detect, or
the upload directory cannot be created or written.

When raising the limits, keep `files.max-request-size` well above `max-batch-files × max-file-size` to leave
room for the multipart headers, and keep Tomcat's `maxPartCount` at `files.max-batch-files + 1` or more.

### Storage layout

```
<upload-dir>/
  f_1760954400000_7fa3b1          the file bytes
  f_1760954400000_7fa3b1.json     metadata (filename, type, size, createdAt)
  .staging/                       temporary files while an upload is being written
```

The bytes are moved into place first and the `.json` last, so a file only shows up once both are complete.
Leftovers in `.staging/` are deleted at startup. The original filename is only stored in the metadata and
never used as a path on disk.

## Try it with cURL

Bash (on Windows use Git Bash, or call `curl.exe` in PowerShell). You need a valid `report.pdf` and a
text file `blocked.txt`.

```
BASE=http://localhost:8080/file-upload

# single upload: 201 Created, Location = downloadUrl
curl -i -F 'file=@report.pdf;type=application/pdf' "$BASE/api/files"

# mixed batch: 200, one OK and one UNSUPPORTED_TYPE item
curl -i -F 'files=@report.pdf;type=application/pdf' \
  -F 'files=@blocked.txt;type=text/plain' "$BASE/api/files/batch"

# list
curl -i "$BASE/api/files"

# download and compare
FILE_ID='<id-from-upload-response>'
curl -fS -D - -o downloaded.pdf "$BASE/api/files/$FILE_ID"
cmp report.pdf downloaded.pdf
```

## Try it with Postman

1. `POST http://localhost:8080/file-upload/api/files`
2. Body → **form-data**. Add the key `file`, switch its type from Text to **File**, choose a file.
3. Do not set the `Content-Type` header yourself; Postman adds it with the multipart boundary.
4. For the batch, use `POST .../api/files/batch` and add several rows with the key `files`, each of type File.

Any other key (also a text field) is rejected with `400 INVALID_REQUEST`.

## Swagger UI

| What         | URL                                                 |
|--------------|-----------------------------------------------------|
| Swagger UI   | `http://localhost:8080/file-upload/swagger-ui.html` |
| OpenAPI JSON | `http://localhost:8080/file-upload/v3/api-docs`     |

In Swagger UI, open an endpoint, click **Try it out**, choose the file(s) and click **Execute**. For the
batch, use **Add item** to add more files. The download endpoint shows a download link for the response.

## Acceptance scenarios (D-03)

"Automated" means covered by a test in `./gradlew check` (they all pass). The tests use real HTTP requests
against an embedded Tomcat under `/file-upload` with a temporary upload directory. "On Tomcat" lists what has
to be checked by hand on the external Tomcat 11 with the WAR; fill in the last column when you have done it.

| ID   | Scenario                                   | Automated (test class)                                                                                                                     | On Tomcat                                                                                     | Tomcat result |
|------|--------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------|---------------|
| U-01 | Valid PNG, JPEG and PDF                    | Yes: `SingleUploadTest`, `ListAndDownloadTest`                                                                                              | cURL / Postman / Swagger upload and download                                                  |               |
| U-02 | Empty file and size boundary               | Yes: `SingleUploadTest`, `FileValidatorTest`                                                                                                | Optional                                                                                      |               |
| U-03 | Spoofed or generic type                    | Yes: `SingleUploadTest`, `FileValidatorTest`                                                                                                | `blocked.txt` in the mixed batch                                                              |               |
| U-04 | Malformed or wrong request shape           | Yes: `SingleUploadTest`, `BatchUploadTest`, `ParserHttpTest`                                                                                | Optional                                                                                      |               |
| U-05 | Batch count and upper bound                | Yes: `BatchUploadTest`, `ParserHttpTest` (10 × 2 MiB, 11 files), `PartCountLimitHttpTest`                                                   | 11 files → 400 (needs `maxPartCount` ≥ 11)                                                     |               |
| U-06 | Mixed and all-invalid batches              | Yes: `BatchUploadTest`                                                                                                                      | Mixed batch with cURL, compare the list before and after                                      |               |
| U-07 | Request ceiling with valid parts           | Yes: `RequestLimitHttpTest` (3MB ceiling, `max-swallow-size=-1`)                                                                            | `files.max-request-size=3MB` in the external file, two 2 MiB files → JSON 413 (needs `maxSwallowSize`) |               |
| U-08 | Interrupted upload and retry               | Yes: `ParserHttpTest` (socket closed mid-body, then retry)                                                                                  | Optional                                                                                      |               |
| S-01 | Empty list and sort order                  | Yes: `ListAndDownloadTest`, `FileStorageTest`                                                                                               | Empty list after first deploy                                                                 |               |
| S-02 | Download and attachment filename           | Yes: `ListAndDownloadTest`, `SingleUploadTest`, `FilenamesTest`                                                                             | Download with cURL and `cmp`                                                                  |               |
| S-03 | Unknown ID and traversal input             | Yes: `ListAndDownloadTest`, `FileStorageTest`, `FileIdsTest`                                                                                | Traversal-shaped URL is denied by Tomcat or the app                                           |               |
| S-04 | Concurrent uploads with the same name      | Yes: `FileStorageTest` (two threads, same name, different bytes)                                                                            | Optional                                                                                      |               |
| S-05 | Storage write fails mid-upload             | Yes: `StorageFailureTest`, `FileStorageTest`                                                                                                | Not checked by hand (needs a failing disk)                                                    |               |
| S-06 | Restart and incomplete storage             | Yes: `FileStorageTest` (fresh `FileStorage` over the same directory), `UploadDirectoryTest` (staging cleanup), `ListAndDownloadTest` (hidden leftovers, missing bytes → 500) | Restart Tomcat, then list and download an earlier upload (also part of D-02)                  |               |
| S-07 | Configuration and startup                  | Yes: `StartupConfigurationTest` (defaults, external file, `-D` over file, invalid config, upload dir that cannot be created), `FilesPropertiesTest`           | External file 3MB override + restart; environment variable vs `-D` precedence                 |               |
| S-08 | WAR context and Swagger                    | Yes: `OpenApiDocsTest`; context path in all HTTP tests (`/file-upload`)                                                                     | Both uploads in Swagger UI, `/v3/api-docs`; redeploy as `/file-upload-test`, check URLs        |               |
| S-09 | Coverage gate                              | Yes: `./gradlew check` runs `jacocoTestCoverageVerification` (minimum 80% lines)                                                            | –                                                                                             | –             |

## Project layout

```
src/main/java/com/example/fileupload/
  config/      FilesProperties (files.* settings), UploadDirectory (startup checks), OpenApiConfig
  error/       ErrorCode, ApiError, ApiException, ApiExceptionHandler (JSON errors)
  storage/     FileStorage (disk), FileIds, Filenames, FileMetadata
  validation/  FileType (magic bytes), FileValidator (empty → size → type)
  web/         FileController, FileApi (Swagger annotations), response records
```
