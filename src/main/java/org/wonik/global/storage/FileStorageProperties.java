package org.wonik.global.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 파일 저장 설정. 운영에서는 FILE_STORAGE_ROOT(저장 경로)와 FILE_ENCRYPTION_KEY(Base64 32바이트 키)를 환경변수로 주입한다.
 * maxSizeBytes는 업로드 한 파일의 최대 크기(기본 20MiB).
 */
@ConfigurationProperties(prefix = "app.file-storage")
public record FileStorageProperties(
	String root,
	String encryptionKey,
	@DefaultValue("20971520") long maxSizeBytes
) {
}
