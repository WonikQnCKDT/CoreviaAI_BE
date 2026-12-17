package org.wonik.coreviaai_be.domain.system.admin.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.system.admin.service.result.AdminProjectOptionResult;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminProjectOptionService {

	private final ProjectRepository projectRepository;

	public CursorPage<AdminProjectOptionResult> findPage(final CursorPageRequest page) {
		return CursorPage.of(
			projectRepository.findPageForAdminOptions(page.cursorId(), page.fetchPageable()),
			page.size(),
			project -> project.getId()
		).map(project -> new AdminProjectOptionResult(project.getId(), project.getCode(), project.getName()));
	}
}
