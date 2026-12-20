package com.example.fileupload.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Title shown in Swagger UI (/swagger-ui.html) and in /v3/api-docs (NFR-09). */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI fileUploadOpenApi() {
        return new OpenAPI().info(new Info()
                .title("File Upload Service")
                .version("1.0")
                .description("Upload, list and download PNG, JPEG and PDF files."));
    }
}
