package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFeatureAssignment;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskSnapshotWriter;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcWorker;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.support.ApiIntegrationTestSupport;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/**
 * 인력 편중 조회는 프로젝트의 최신 스냅샷을 읽는다. 스냅샷은 고정 값으로 저장해 시계에 기대지 않는다.
 * 권한: PM·시스템 관리자는 담당자별, 경영진은 부서 인원 수만, 그 밖은 조회 불가.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OverloadQueryApiIntegrationTest extends ApiIntegrationTestSupport {

	private static final LocalDate BASE = LocalDate.of(2026, 11, 9);

	@Autowired
	private RiskSnapshotWriter snapshotWriter;
	@Autowired
	private ProjectRepository projectRepository;
	@Autowired
	private ProjectFeatureAssignmentRepository featureAssignmentRepository;
	@Autowired
	private ProjectMemberRepository memberRepository;

	private Long projectId;
	private User pm;
	private User developer;
	private User outsider;
	private User edge;
	private User qa;
	private Long childDepartmentId;
	private String childDepartmentName;

	@BeforeEach
	void arrange() {
		final var parent = saveDepartment("편중상위", null);
		final var child = saveDepartment("편중하위", parent.getId());
		final var other = saveDepartment("편중외부", null);
		childDepartmentId = child.getId();
		childDepartmentName = child.getName();

		pm = saveUser("ov-pm", USER_PASSWORD, SystemRole.USER, parent.getId());
		developer = saveUser("ov-dev", USER_PASSWORD, SystemRole.USER, child.getId());
		qa = saveUser("ov-qa", USER_PASSWORD, SystemRole.USER, child.getId());
		final User business = saveUser("ov-biz", USER_PASSWORD, SystemRole.USER, child.getId());
		outsider = saveUser("ov-out", USER_PASSWORD, SystemRole.USER, other.getId());
		edge = saveUser("ov-edge", USER_PASSWORD, SystemRole.USER, child.getId());

		final Project project = projectRepository.save(Project.create(
			"OVLD01", "편중 프로젝트", LocalDate.of(2026, 11, 2), LocalDate.of(2026, 12, 31),
			ProjectVisibility.COMPANY, 2L, Methodology.WATERFALL,
			DepartmentType.SW, pm.getId()));
		projectId = project.getId();
		featureAssignmentRepository.save(ProjectFeatureAssignment.of(projectId, ProjectFeature.WBS));
		memberRepository.save(ProjectMember.of(projectId, pm.getId(), ProjectActor.PM));
		memberRepository.save(ProjectMember.of(projectId, developer.getId(), ProjectActor.DEVELOPER));
		memberRepository.save(ProjectMember.of(projectId, qa.getId(), ProjectActor.QA));
		memberRepository.save(ProjectMember.of(projectId, business.getId(), ProjectActor.BUSINESS_OWNER));
		memberRepository.save(ProjectMember.of(projectId, outsider.getId(), ProjectActor.DEVELOPER));
		memberRepository.save(ProjectMember.of(projectId, edge.getId(), ProjectActor.DEVELOPER));

		snapshotWriter.save(new RiskResult(
			projectId,
			BASE,
			LocalDate.of(2026, 12, 31),
			LocalDate.of(2026, 12, 31),
			0,
			List.of(),
			List.of(
				person(developer, "12.10", "5.00", "7.10", "242.00", OverloadJudge.Judgment.OVERLOAD_RISK),
				person(outsider, "12.10", "5.00", "7.10", "242.00", OverloadJudge.Judgment.OVERLOAD_RISK),
				person(edge, "12.00", "5.00", "7.00", "240.00", OverloadJudge.Judgment.OVERLOAD_RISK),
				person(qa, "1.00", "5.00", "-4.00", "20.00", OverloadJudge.Judgment.NORMAL))),
			RiskRecalcWorker.RULE_VERSION,
			Instant.parse("2026-11-09T00:01:00Z"));
	}

	@Test
	@DisplayName("PM은 과부하 담당자만 보고, 정상인 담당자는 목록에 없다")
	void pmSeesOverloadedAssigneesFromLatestSnapshot() throws Exception {
		final Cookie pmCookie = loginOk(pm.getLoginId(), USER_PASSWORD);
		final JsonNode pmView = readResponse(getAs(pmCookie, "/api/projects/{projectId}/risk-overloads", projectId));

		assertThat(pmView.get("scope").asString()).isEqualTo("ASSIGNEES");
		assertThat(pmView.get("thresholdPercent").asInt()).isEqualTo(100);
		assertThat(pmView.get("runDate").asString()).isEqualTo("2026-11-09");
		final List<Long> assigneeIds = new ArrayList<>();
		pmView.get("assignees").forEach(node -> {
			final Long assigneeId = node.get("userId").asLong();
			assigneeIds.add(assigneeId);
			final String expectedAllocation = edge.getId().equals(assigneeId) ? "240.00" : "242.00";
			assertThat(new BigDecimal(node.get("allocationPercent").asString())).isEqualByComparingTo(expectedAllocation);
			assertThat(node.get("availableDays").asInt()).isEqualTo(5);
		});
		assertThat(assigneeIds).containsExactlyInAnyOrder(developer.getId(), outsider.getId(), edge.getId());
		assertThat(pmView.get("departments").size()).isZero();
	}

	@Test
	@DisplayName("시스템 관리자는 /api/projects 경로 규칙상 이 조회에 닿지 못한다(보안 설정 확인 필요)")
	void systemAdminIsBlockedByProjectRouteRule() throws Exception {
		final User admin = saveUser("ov-admin", USER_PASSWORD, SystemRole.SYSTEM_ADMIN, childDepartmentId);
		final Cookie cookie = loginOk(admin.getLoginId(), USER_PASSWORD);
		expectError(getAs(cookie, "/api/projects/{projectId}/risk-overloads", projectId), ErrorCode.NOT_FOUND);
	}

	@Test
	@DisplayName("개발자는 담당자별 값을 볼 수 없다")
	void developerIsRejected() throws Exception {
		final Cookie devCookie = loginOk(developer.getLoginId(), USER_PASSWORD);
		expectError(getAs(devCookie, "/api/projects/{projectId}/risk-overloads", projectId),
			ErrorCode.OVERLOAD_VIEW_FORBIDDEN);
	}

	@Test
	@DisplayName("경영진은 소속 범위 부서의 인원 수만 보고 이름과 범위 밖 부서는 없다")
	void executiveSeesDepartmentCountsOnly() throws Exception {
		final User executive = saveUser("ov-exec", USER_PASSWORD, SystemRole.EXECUTIVE, childDepartmentId);
		final Cookie cookie = loginOk(executive.getLoginId(), USER_PASSWORD);
		final JsonNode view = readResponse(getAs(cookie, "/api/projects/{projectId}/risk-overloads", projectId));

		assertThat(view.get("scope").asString()).isEqualTo("DEPARTMENTS");
		assertThat(view.get("assignees").size()).isZero();
		assertThat(view.get("departments")).hasSize(1);
		assertThat(view.get("departments").get(0).get("name").asString()).isEqualTo(childDepartmentName);
		assertThat(view.get("departments").get(0).get("overloadedCount").asInt()).isEqualTo(2);
		assertThat(view.toString()).doesNotContain(developer.getName()).doesNotContain(outsider.getName());
	}

	@Test
	@DisplayName("현업 담당자와 로그인하지 않은 사용자는 조회할 수 없다")
	void businessOwnerAndAnonymousAreRejected() throws Exception {
		final Cookie business = loginOk("ov-biz", USER_PASSWORD);
		expectError(getAs(business, "/api/projects/{projectId}/risk-overloads", projectId),
			ErrorCode.OVERLOAD_VIEW_FORBIDDEN);
		expectError(getAs(null, "/api/projects/{projectId}/risk-overloads", projectId), ErrorCode.UNAUTHORIZED);
	}

	private static PersonLoadResult person(final User user, final String w01, final String w02,
		final String w03, final String w04, final OverloadJudge.Judgment judgment) {
		return new PersonLoadResult(user.getId(),
			new BigDecimal(w01), new BigDecimal(w02), new BigDecimal(w03), new BigDecimal(w04), judgment);
	}
}
