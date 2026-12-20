package com.example.fileupload;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
class FileuploadApplicationTests {

	@TempDir
	static Path uploadDir;

	@DynamicPropertySource
	static void uploadDir(DynamicPropertyRegistry registry) {
		registry.add("files.upload-dir", uploadDir::toString);
	}

	@Test
	void contextLoads() {
	}

}
