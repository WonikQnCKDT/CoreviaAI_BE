package org.wonik.coreviaai_be.domain.project.entity.type;

/**
 * 행위별 권한 범위(FR-PRJ-15). 여러 액터의 권한은 합집합으로 합치므로, 권한이 넓은 순서대로 선언한다(NONE < OWN < ALL).
 * <ul>
 *   <li>ALL: 프로젝트 안의 모든 대상에 대해 행위할 수 있다.</li>
 *   <li>OWN: 작성자 본인이 만든 대상에만 행위할 수 있다. 담당 업무 같은 추가 규칙은 별도로 검증한다.</li>
 *   <li>NONE: 허용하지 않는다(기본 거부).</li>
 * </ul>
 */
public enum ProjectPermissionScope {
	NONE,
	OWN,
	ALL
}
