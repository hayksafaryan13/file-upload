# file-upload

Course project: a small REST service for uploading, listing and downloading files. Spring Boot, packaged as a WAR for Tomcat 11.

The full spec is docs/File_Upload_Service_Requirements.pdf. docs/requirements.md is the same text copied out of the PDF so it's easier to search. If they ever disagree, go with the PDF. Please don't edit either of them. When you work on something, look up the requirement IDs it touches (FR-xx, NFR-xx, U-xx, S-xx) and follow them closely.

One thing about paths: NFR-03 says `file-upload/src/main/resources/application.properties`. `file-upload/` is just this folder, so the file is `src/main/resources/application.properties`. Don't create a nested folder.

I have to demo this and explain the code myself, so keep it simple and readable. Comments only where something isn't obvious.

## Stack

Java 21, Gradle (Groovy), Spring Boot 4.1.2, package com.example.fileupload. The build output is file-upload.war, deployed to an external Tomcat 11.0.x under /file-upload.

Libraries: spring-boot-starter-webmvc, spring-boot-starter-tomcat-runtime (providedRuntime), springdoc-openapi-starter-webmvc-ui 3.2.0, the test starter and jacoco. That's it, ask me before adding anything else.

No database, files go on disk. Errors only use the six codes from the spec (INVALID_REQUEST, EMPTY_FILE, MAX_SIZE_EXCEEDED, UNSUPPORTED_TYPE, NOT_FOUND, INTERNAL_ERROR). application.properties has to stay exactly like the NFR-03 block, import line first.

Spring Boot 4 is pretty new, so if something doesn't compile, check what's actually on the classpath instead of going by Boot 3 examples.

## Things I've already decided

- File type detection: our own magic-byte check, no Tika. PNG = `89 50 4E 47 0D 0A 1A 0A`, JPEG = `FF D8 FF`, PDF = `%PDF-`
- Declared content type: compare case-insensitively and ignore anything after ";". image/jpg and image/pjpeg are fine for a JPEG. No type or application/octet-stream -> just use what we detected. Any other type that doesn't match the bytes -> 415 UNSUPPORTED_TYPE.
- If the allowlist in the config has a type we can't detect (e.g. image/gif), the app should refuse to start with a clear log message.
- Parts other than `file` / `files` (incl. normal text fields) -> 400 INVALID_REQUEST.
- Form sent with no file chosen (empty filename, 0 bytes) -> 400 EMPTY_FILE.
- Filenames: keep only the last part after / or \, strip control characters, use "file" if nothing is left. Original names are only for display, never used in paths on disk.
- IDs: `f_<epochMillis>_<6 hex chars from a random UUID>`, lowercase. Check against `^f_\d{13}_[0-9a-f]{6}$` before touching the filesystem. createdAt uses the same millis, ISO-8601 UTC.
- Storage: the bytes plus an `<id>.json` sidecar in the upload dir, temp files in `.staging/`. Move the bytes first and the sidecar last (atomic moves). No sidecar = not committed, so don't list it. Use the Jackson that comes with Boot.
- Create files in a way that two uploads can never overwrite each other.
- Any multipart parser byte-size error (file or request bytes) -> 413 MAX_SIZE_EXCEEDED with details.limitBytes = max-request-size in bytes and details.scope = "REQUEST".
- Only byte limits give 413. Too many parts (Tomcat's maxPartCount) is a wrong request shape -> 400 INVALID_REQUEST, never 413. Tomcat's part-count limit must not reject 11 small files before our own batch-count check runs (Tomcat 11 default maxPartCount is 50; README: keep maxPartCount >= files.max-batch-files + 1).
- Request-level 413 message: "Request too large. Max <n> bytes."
- Delete leftover .staging entries at startup.
- Fixed message texts: "File too large. Max <n> bytes." and "Allowed types: image/png, image/jpeg, application/pdf" (built from the allowlist). For the other messages, anything short and clear.
- Unknown URLs / wrong methods: leave Spring's default.
- Don't change the Tomcat installed on my machine. Tune the embedded one in tests if needed and put the server.xml settings (maxSwallowSize, maxPartCount etc.) in the README, I'll set them myself.
- HTTP tests: @SpringBootTest with a random port + java.net.http.HttpClient. For the aborted upload test (U-08) a plain Socket is ok. No extra test libraries.

## Build

`.\gradlew test` after every change.

`.\gradlew clean check bootWar` is the full build. It has to produce build/libs/file-upload.war and the JaCoCo report, and fail under 80% line coverage.

If clean complains that something in build/ is locked, run `.\gradlew --stop` and try again. Don't kill other processes.

If Gradle can't download something because of a certificate error (Avast), add -Djavax.net.ssl.trustStoreType=Windows-ROOT to the gradlew command.

## Progress

- [x] 1. gradle setup + application.properties (full clean build not checked yet)
- [x] 2. FilesProperties + startup validation (NFR-03, NFR-08, S-07)
- [x] 3. errors: ErrorCode, ApiError, exception handler (error table on page 2, incl. the parser 413 and the generic 500)
- [x] 4. type detection + validation: empty, then size, then type (FR-06, FR-07, U-02, U-03)
- [x] 5. storage + id generator (NFR-05/06/07, S-04, S-05, S-06)
- [x] 6. POST /api/files (FR-01, FR-05, U-01, U-04, urls for S-08)
- [x] 7. POST /api/files/batch (FR-02, U-05, U-06, S-05)
- [x] 8. GET /api/files and GET /api/files/{id} (FR-03, FR-04, S-01, S-02, S-03, S-06)
- [x] 9. real HTTP tests: bad boundary, non-multipart, 3MB request limit, 10 x 2MiB, 11 files, aborted upload + retry (NFR-04, NFR-10, U-07, U-08)
- [ ] 10. swagger docs + a test for /v3/api-docs (NFR-09)
- [ ] 11. README (build, tomcat deploy + connector settings, config overrides, curl, postman, swagger urls) + a table of which U/S scenarios are automated vs checked on tomcat (D-01, D-03). Full build passes with coverage.

## How I want you to work

Go through the steps in order without waiting for me in between. Only stop to ask if you need a decision that isn't here or in the spec.

After each step: tests pass, tick it off above, commit as "Step N: ...". Don't push and don't amend/reset/rebase anything, I push myself.

Tests go with the code and use @TempDir, never /tmp/uploads. Don't exclude classes from coverage to hit 80%, write tests instead. The 80% only has to pass by step 11.

Leave .idea/ and the gradle wrapper alone.

When you stop, tell me briefly what's done, the test results, the commits, and anything I should look at.
