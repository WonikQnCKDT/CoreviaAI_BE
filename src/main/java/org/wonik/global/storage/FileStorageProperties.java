package org.wonik.global.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 파일 저장 경로(app.file-storage.root). 운영에서는 환경변수 FILE_STORAGE_ROOT로 주입한다. */
@ConfigurationProperties(prefix = "app.file-storage")
public record FileStorageProperties(String root) {
}
