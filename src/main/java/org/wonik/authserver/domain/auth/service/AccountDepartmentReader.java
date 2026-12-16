package org.wonik.authserver.domain.auth.service;

import java.util.List;

import org.wonik.global.common.type.SystemRole;

/** 인증 응답에 필요한 사용자 부서 정보의 업무 모듈 경계. */
public interface AccountDepartmentReader {

	AccountDepartmentInfo read(Long departmentId, SystemRole systemRole);

	record AccountDepartmentInfo(Long departmentId, String departmentName, List<Long> scopeDepartmentIds) {
		public AccountDepartmentInfo {
			scopeDepartmentIds = List.copyOf(scopeDepartmentIds);
		}
	}
}
