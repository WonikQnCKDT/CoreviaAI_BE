package org.wonik.coreviaai_be.domain.project.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.wonik.coreviaai_be.domain.project.dto.response.FileMenuProjectResponse;
import org.wonik.coreviaai_be.domain.project.service.FileMenuProjectService;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.response.ApiResponse;

import lombok.RequiredArgsConstructor;

/** 파일 메뉴의 내 프로젝트 목록(SCRUM-206). 일반 사용자·경영진만 쓰고, 시스템 관리자는 404다. */
@RestController
@RequiredArgsConstructor
public class FileMenuProjectController {

	public static final String PATH = "/api/me/file-projects";

	private final FileMenuProjectService fileMenuProjectService;

	@GetMapping(PATH)
	public ApiResponse<List<FileMenuProjectResponse>> findMyFileProjects(final AuditActor actor) {
		return ApiResponse.success(fileMenuProjectService.findMyFileProjects(actor.userId()));
	}
}
