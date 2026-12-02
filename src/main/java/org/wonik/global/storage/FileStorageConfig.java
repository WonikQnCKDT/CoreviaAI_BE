package org.wonik.global.storage;

import java.nio.file.Path;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(FileStorageProperties.class)
public class FileStorageConfig {

	@Bean
	FileStorage fileStorage(final FileStorageProperties properties) {
		return new EncryptedFileStorage(new LocalFileStorage(Path.of(properties.root())), properties.encryptionKey());
	}
}
