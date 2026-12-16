package org.wonik.coreviaai_be.domain.project.dto.request;

/**
 * 폴더 이름 바꾸기(SCRUM-207). 이름 규칙(FileNameRules.folderName)은 권한·폴더 확인 뒤 서비스에서 본다.
 * 그래야 권한 없는 요청이 이름 오류(400)보다 403·404를 먼저 받는다(명세 판정 순서).
 */
public record RenameFileFolderRequest(String name) {
}
