package org.wonik.coreviaai_be.domain.organization.department.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.authserver.domain.auth.service.AccountDepartmentReader;
import org.wonik.coreviaai_be.domain.organization.department.repository.DepartmentRepository;
import org.wonik.coreviaai_be.domain.project.policy.ProjectVisibilityPolicy;
import org.wonik.global.common.type.SystemRole;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DepartmentAccountDepartmentReader implements AccountDepartmentReader {

	private final DepartmentRepository departmentRepository;
	private final ProjectVisibilityPolicy visibilityPolicy;

	@Override
	@Transactional(readOnly = true)
	public AccountDepartmentInfo read(final Long departmentId, final SystemRole systemRole) {
		if (departmentId == null) {
			return new AccountDepartmentInfo(null, null, List.of());
		}
		final String departmentName = departmentRepository.findById(departmentId)
			.map(department -> department.getName())
			.orElse(null);
		final List<Long> scopeDepartmentIds = systemRole == SystemRole.EXECUTIVE
			? visibilityPolicy.executiveScope(departmentId).stream().sorted().toList()
			: List.of();
		return new AccountDepartmentInfo(departmentId, departmentName, scopeDepartmentIds);
	}
}
