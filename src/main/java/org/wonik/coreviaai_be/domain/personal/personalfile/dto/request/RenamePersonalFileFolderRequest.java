package org.wonik.coreviaai_be.domain.personal.personalfile.dto.request;

/** 개인 폴더 이름 바꾸기(SCRUM-207). 이름 규칙은 본인 폴더 확인 뒤 서비스에서 본다(프로젝트 폴더와 같음). */
public record RenamePersonalFileFolderRequest(String name) {
}
