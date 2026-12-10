package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.department.entity.Department;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/**
 * FR-PRJ-01·06·09 프로젝트 생성을 HTTP·DB 경계에서 검증한다(통합 테스트, 인수 기준 단위로 테스트를 나눈다).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectCreateApiIntegrationTest extends ProjectApiTestSupport {

	@Autowired
	private ProjectRepository projectRepository;

	@Test
	void rejectsUnknownTemplateEvenWithExplicitPhases() throws Exception {
		final Map<String, Object> body = validCreateBody("BAD-TEMPLATE");
		body.put("template", "UNKNOWN");
		body.put("phases", List.of("Plan"));

		expectError(create(loginAs(creator), body), ErrorCode.TEMPLATE_NOT_FOUND);
		assertThat(projectRepository.count()).isZero();
	}

	@Test
	void usesTemplateMethodologyWhenOmitted() throws Exception {
		final Map<String, Object> body = validCreateBody("TEMPLATE-DEFAULT");
		body.remove("methodology");
		assertThat(readResponse(create(loginAs(creator), body)).get("methodology").asString())
			.isEqualTo("WATERFALL");
	}

	@Test
	void validatesAndPersistsPermissionOverridesAtCreation() throws Exception {
		final Cookie cookie = loginAs(creator);
		final Map<String, Object> invalid = validCreateBody("BAD-PERMISSION");
		invalid.put("permissions", List.of(body("actor", "PM", "action", "PROJECT_SETTINGS", "scope", "NONE")));
		expectError(create(cookie, invalid), ErrorCode.PM_REQUIRED_PERMISSION_LOCKED);

		final Map<String, Object> body = validCreateBody("CUSTOM-PERMISSION");
		body.put("gateApproverActor", "DEVELOPER");
		body.put("permissions", List.of(body("actor", "DEVELOPER", "action", "DELIVERABLE_REVIEW", "scope", "ALL")));
		final long id = readResponse(create(cookie, body)).get("id").asLong();
		assertThat(phasesOf(cookie, id).get(0).get("gateApproverActor").asString()).isEqualTo("DEVELOPER");
		assertThat(jdbcTemplate.queryForObject("select scope from project_action_permissions where project_id = ? and actor = ? and action_key = ?",
			String.class, id, "DEVELOPER", "DELIVERABLE_REVIEW")).isEqualTo("ALL");
		assertThat(auditLogs(AuditAction.PROJECT_CREATED)).singleElement()
			.satisfies(log -> assertThat(log.getDetails()).contains("DELIVERABLE_REVIEW", "DEVELOPER"));
	}

	@Test
	void itTemplateDoesNotCreateDefaultPhasesWithoutWbsOrGate() throws Exception {
		final Map<String, Object> body = validCreateBody("NO-PHASES");
		body.put("features", List.of("BOARD"));
		body.remove("gateApproverActor");
		final Cookie cookie = loginAs(creator);
		final long id = readResponse(create(cookie, body)).get("id").asLong();
		assertThat(phasesOf(cookie, id)).isEmpty();
	}

	@Test
	@DisplayName("폭포수로 생성하면 생성자가 PM이 되고, 5단계·게이트가 만들어지며 승인자가 모든 게이트에 적용된다")
	void createWaterfallProject() throws Exception {
		final Cookie cookie = loginAs(creator);
		final JsonNode project = readResponse(create(cookie, validCreateBody("PUR-2026")));

		assertThat(project.get("code").asString()).isEqualTo("PUR-2026");
		assertThat(project.get("template").asString()).isEqualTo("IT_PROJECT");
		assertThat(project.get("methodology").asString()).isEqualTo("WATERFALL");
		assertThat(project.get("status").asString()).isEqualTo("PLANNED");
		assertThat(project.get("pms").valueStream().map(pm -> pm.get("id").asLong()).toList())
			.containsExactly(creator.getId());
		assertThat(project.get("pms").get(0).get("name").asString()).isEqualTo(creator.getName());
		assertThat(project.get("createdBy").asLong()).isEqualTo(creator.getId());
		assertThat(project.get("departments").valueStream().map(d -> d.get("name").asString()).toList())
			.containsExactly("개발팀");
		assertThat(project.get("features").valueStream().map(JsonNode::asString).toList())
			.containsExactly("WBS", "KANBAN", "DELIVERABLE");
		assertThat(project.get("actors").valueStream().map(JsonNode::asString).toList())
			.containsExactly("PM", "BUSINESS_OWNER", "DEVELOPER");
		// 멤버는 별도 커서 목록으로 조회한다. 등록순(id 오름차순)이라 생성자 PM이 먼저, 초대 멤버는 userId 순으로 저장된다.
		assertThat(project.has("members")).isFalse();
		assertThat(membersOf(cookie, project.get("id").asLong()).valueStream()
			.map(m -> m.get("userId").asLong() + ":" + m.get("actor").asString()).toList())
			.containsExactly(
				creator.getId() + ":PM",
				developer.getId() + ":DEVELOPER",
				businessOwner.getId() + ":BUSINESS_OWNER"
			);

		// 상세는 운영 방식과 무관한 공통 정보만 담고, 단계·게이트는 별도 API로 조회한다.
		assertThat(project.has("phases")).isFalse();
		final JsonNode phases = phasesOf(cookie, project.get("id").asLong());
		assertThat(phases.valueStream().map(p -> p.get("name").asString()).toList())
			.containsExactly("분석", "설계", "개발", "테스트", "이행");
		assertThat(phases.valueStream().toList()).allSatisfy(phase -> {
			assertThat(phase.get("status").asString()).isEqualTo("NOT_STARTED");
			assertThat(phase.get("gateStatus").asString()).isEqualTo("PENDING");
			assertThat(phase.get("gateApproverActor").asString()).isEqualTo("BUSINESS_OWNER");
		});

		assertThat(auditLogs(AuditAction.PROJECT_CREATED)).singleElement().satisfies(log -> {
			assertThat(log.getTargetType()).isEqualTo(AuditTargetType.PROJECT);
			assertThat(log.getTargetId()).isEqualTo(project.get("id").asLong());
			assertThat(log.getActorUserId()).isEqualTo(creator.getId());
		});
	}

	@Test
	@DisplayName("⑤ 멤버와 ⑥ 게이트 승인자는 선택이다: 생략하면 PM만 멤버이고 게이트 승인자는 미지정이다")
	void membersAndApproverAreOptional() throws Exception {
		final Map<String, Object> body = validCreateBody("ERP-1");
		body.remove("members");
		body.put("gateApproverActor", null);
		body.put("actors", List.of("PM"));
		body.put("features", List.of("WBS"));

		final Cookie cookie = loginAs(creator);
		final JsonNode project = readResponse(create(cookie, body));

		final JsonNode members = membersOf(cookie, project.get("id").asLong());
		assertThat(members).hasSize(1);
		assertThat(members.get(0).get("actor").asString()).isEqualTo("PM");
		assertThat(phasesOf(cookie, project.get("id").asLong()).valueStream().toList())
			.hasSize(5)
			.allSatisfy(phase -> assertThat(phase.get("gateApproverActor").isNull()).isTrue());
	}

	@Test
	@DisplayName("방법론 미지정 프로젝트도 생성 요청의 이름·순서대로 사용자 정의 단계를 만들 수 있다")
	void createCustomPhasesWithoutMethodology() throws Exception {
		final Map<String, Object> body = validCreateBody("CUS-1");
		body.put("template", "IT_PROJECT");
		body.put("methodology", "NONE");
		body.put("phases", List.of("준비", "실행", "검토"));

		final long projectId = readResponse(create(loginAs(creator), body)).get("id").asLong();

		assertThat(phasesOf(loginAs(creator), projectId).valueStream()
			.map(phase -> phase.get("name").asString()).toList()).containsExactly("준비", "실행", "검토");
	}

	@Test
	@DisplayName("빈 템플릿은 요청으로 단계를 넣으면 거부한다(SCRUM-173)")
	void emptyTemplateRejectsRequestPhases() throws Exception {
		final Map<String, Object> body = validCreateBody("CUS-3");
		body.put("template", "EMPTY");
		body.put("methodology", "NONE");
		body.put("features", List.of("MEETING", "FILE"));
		body.put("gateApproverActor", null);
		body.put("phases", List.of("분석"));

		expectError(create(loginAs(creator), body), ErrorCode.EMPTY_TEMPLATE_PHASES_NOT_ALLOWED);
	}

	@Test
	@DisplayName("생성 단계 목록은 최대 20개이며 공백 이름과 100자 초과 이름을 거부한다")
	void customPhaseValidation() throws Exception {
		final Cookie cookie = loginAs(creator);
		final Map<String, Object> tooMany = validCreateBody("CUS-1");
		tooMany.put("phases", java.util.stream.IntStream.rangeClosed(1, 21).mapToObj(i -> "단계 " + i).toList());
		create(cookie, tooMany).andExpect(status().isBadRequest());

		final Map<String, Object> blank = validCreateBody("CUS-2");
		blank.put("phases", List.of("준비", "   "));
		create(cookie, blank).andExpect(status().isBadRequest());

		final Map<String, Object> longName = validCreateBody("CUS-3");
		longName.put("phases", List.of("가".repeat(101)));
		create(cookie, longName).andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("코드는 대문자로 저장되고, 대소문자만 다른 코드는 중복으로 거부된다(409)")
	void duplicateCodeIsRejected() throws Exception {
		final Cookie cookie = loginAs(creator);
		assertThat(readResponse(create(cookie, validCreateBody("erp-1"))).get("code").asString()).isEqualTo("ERP-1");

		expectError(create(cookie, validCreateBody("ERP-1")), ErrorCode.DUPLICATE_PROJECT_CODE);
		expectError(create(cookie, validCreateBody("Erp-1")), ErrorCode.DUPLICATE_PROJECT_CODE);
		assertThat(projectRepository.count()).isEqualTo(1);
	}

	@Test
	@DisplayName("필수 항목(명칭·코드·공개 범위·템플릿·운영 방식·부서 유형·액터·기능 구성) 누락, 코드 형식 오류는 400이고 아무것도 저장되지 않는다")
	void requiredFieldsAndCodeFormat() throws Exception {
		final Cookie cookie = loginAs(creator);
		for (final String field : List.of(
			"name", "code", "visibility", "template", "departmentType", "actors", "features")) {
			final Map<String, Object> body = validCreateBody("ERP-1");
			body.put(field, null);
			create(cookie, body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.success").value(false));
		}
		for (final String code : List.of("E", "-ERP", "ERP_1", "한글코드", "A".repeat(21))) {
			create(cookie, validCreateBody(code)).andExpect(status().isBadRequest());
		}
		assertThat(projectRepository.count()).isZero();
	}

	@Test
	@DisplayName("기간·주관 부서는 생성 후 입력할 수 있어 비워 둔 채 생성할 수 있다")
	void periodAndDepartmentsAreOptional() throws Exception {
		final Map<String, Object> body = validCreateBody("ERP-1");
		body.remove("startDate");
		body.put("endDate", null);
		body.remove("departmentIds");

		final JsonNode project = readResponse(create(loginAs(creator), body));

		assertThat(project.get("startDate").isNull()).isTrue();
		assertThat(project.get("endDate").isNull()).isTrue();
		assertThat(project.get("departments")).isEmpty();
	}

	@Test
	@DisplayName("시작일이 종료일보다 늦으면 거부하고, 같은 날은 허용한다")
	void periodValidation() throws Exception {
		final Cookie cookie = loginAs(creator);
		final Map<String, Object> reversed = validCreateBody("ERP-1");
		reversed.put("startDate", "2027-04-01");
		expectError(create(cookie, reversed), ErrorCode.INVALID_PROJECT_PERIOD);

		final Map<String, Object> sameDay = validCreateBody("ERP-2");
		sameDay.put("startDate", "2027-03-31");
		create(cookie, sameDay).andExpect(status().isOk());
	}

	@Test
	@DisplayName("주관 부서는 여러 개 지정할 수 있고(ID 순 응답), 같은 부서를 두 번 지정하면 거부한다")
	void multipleDepartments() throws Exception {
		final Cookie cookie = loginAs(creator);
		final Map<String, Object> body = validCreateBody("ERP-1");
		body.put("departmentIds", List.of(salesTeam.getId(), devTeam.getId()));

		final JsonNode project = readResponse(create(cookie, body));
		assertThat(project.get("departments").valueStream().map(d -> d.get("id").asLong()).toList())
			.containsExactly(devTeam.getId(), salesTeam.getId());

		final Map<String, Object> duplicate = validCreateBody("ERP-2");
		duplicate.put("departmentIds", List.of(devTeam.getId(), devTeam.getId()));
		expectError(create(cookie, duplicate), ErrorCode.DUPLICATE_PROJECT_DEPARTMENT);
	}

	@Test
	@DisplayName("빈 템플릿 기본값으로 생성하면 단계·게이트가 없고, 단계 조회는 빈 배열이다")
	void createNoPhaseProject() throws Exception {
		final Cookie cookie = loginAs(creator);
		final Map<String, Object> body = validCreateBody("OPS-1");
		body.put("template", "EMPTY");
		body.put("methodology", "NONE");
		body.put("features", List.of("MEETING", "FILE"));
		body.put("gateApproverActor", null);

		final JsonNode project = readResponse(create(cookie, body));

		assertThat(project.get("template").asString()).isEqualTo("EMPTY");
		assertThat(project.get("methodology").asString()).isEqualTo("NONE");
		assertThat(phasesOf(cookie, project.get("id").asLong())).isEmpty();
	}

	@Test
	@DisplayName("단계 없음 프로젝트에는 게이트 승인자·산출물 모듈을 지정할 수 없고, Git 연동은 MVP에서 켤 수 없다")
	void noPhaseRules() throws Exception {
		final Cookie cookie = loginAs(creator);

		final Map<String, Object> approver = validCreateBody("OPS-1");
		approver.put("methodology", "NONE");
		approver.put("phases", List.of());
		approver.put("features", List.of("BOARD"));
		expectError(create(cookie, approver), ErrorCode.GATE_APPROVER_NOT_AVAILABLE);

		final Map<String, Object> deliverable = validCreateBody("OPS-1");
		deliverable.put("methodology", "NONE");
		deliverable.put("phases", List.of());
		deliverable.put("gateApproverActor", null);
		expectError(create(cookie, deliverable), ErrorCode.FEATURE_NOT_AVAILABLE);

		final Map<String, Object> git = validCreateBody("OPS-1");
		git.put("features", List.of("GIT"));
		expectError(create(cookie, git), ErrorCode.FEATURE_NOT_AVAILABLE);

		assertThat(projectRepository.count()).isZero();
	}

	@Test
	@DisplayName("MVP에서 비활성인 운영 방식(애자일)·부서 유형(제조)·액터는 서버에서도 거부한다")
	void disabledOptionsAreRejected() throws Exception {
		final Cookie cookie = loginAs(creator);

		final Map<String, Object> agile = validCreateBody("ERP-1");
		agile.put("methodology", "AGILE");
		expectError(create(cookie, agile), ErrorCode.METHODOLOGY_NOT_AVAILABLE);

		final Map<String, Object> manufacturing = validCreateBody("ERP-1");
		manufacturing.put("departmentType", "MANUFACTURING");
		expectError(create(cookie, manufacturing), ErrorCode.DEPARTMENT_TYPE_NOT_AVAILABLE);

		final Map<String, Object> manufacturingActor = validCreateBody("ERP-1");
		manufacturingActor.put("actors", List.of("PM", "DEPT_STAFF"));
		manufacturingActor.remove("members");
		manufacturingActor.put("gateApproverActor", null);
		expectError(create(cookie, manufacturingActor), ErrorCode.ACTOR_NOT_AVAILABLE);

		assertThat(projectRepository.count()).isZero();
	}

	@Test
	@DisplayName("PM은 해제할 수 없고, 지정하지 않은 액터나 PM 역할로는 멤버를 초대할 수 없다")
	void actorRules() throws Exception {
		final Cookie cookie = loginAs(creator);

		final Map<String, Object> withoutPm = validCreateBody("ERP-1");
		withoutPm.put("actors", List.of("BUSINESS_OWNER", "DEVELOPER"));
		expectError(create(cookie, withoutPm), ErrorCode.PM_ACTOR_REQUIRED);

		final Map<String, Object> unassignedActor = validCreateBody("ERP-1");
		unassignedActor.put("members", List.of(member(developer.getId(), "QA")));
		unassignedActor.put("gateApproverActor", null);
		expectError(create(cookie, unassignedActor), ErrorCode.MEMBER_ACTOR_NOT_ASSIGNED);

		final Map<String, Object> pmRole = validCreateBody("ERP-1");
		pmRole.put("members", List.of(member(developer.getId(), "PM")));
		pmRole.put("gateApproverActor", null);
		expectError(create(cookie, pmRole), ErrorCode.PM_ROLE_NOT_INVITABLE);
	}

	@Test
	@DisplayName("초대 대상: 생성자·중복·경영진·비활성·없는 사용자는 거부하고, 다른 부서 사용자는 허용한다")
	void memberRules() throws Exception {
		final Cookie cookie = loginAs(creator);

		expectError(create(cookie, withSingleMember("ERP-1", creator.getId())), ErrorCode.CREATOR_ALREADY_PM);
		expectError(create(cookie, withSingleMember("ERP-1", itExecutive.getId())), ErrorCode.INVALID_PROJECT_MEMBER);
		expectError(create(cookie, withSingleMember("ERP-1", 999_999L)), ErrorCode.INVALID_PROJECT_MEMBER);

		final User leaver = saveUser("leaver01", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		leaver.deactivate();
		userRepository.save(leaver);
		expectError(create(cookie, withSingleMember("ERP-1", leaver.getId())), ErrorCode.INVALID_PROJECT_MEMBER);

		final Map<String, Object> duplicate = validCreateBody("ERP-1");
		duplicate.put("members", List.of(member(developer.getId(), "DEVELOPER"), member(developer.getId(), "BUSINESS_OWNER")));
		duplicate.put("gateApproverActor", null);
		expectError(create(cookie, duplicate), ErrorCode.DUPLICATE_PROJECT_MEMBER);

		// 현업 담당자는 보통 다른 부서 사람이다(영업팀).
		create(cookie, withSingleMember("ERP-2", businessOwner.getId())).andExpect(status().isOk());
	}

	@Test
	@DisplayName("게이트 승인자는 초대한 멤버 중 PM이 아닌 사람만 지정할 수 있다")
	void gateApproverRules() throws Exception {
		final Cookie cookie = loginAs(creator);

		final Map<String, Object> missing = validCreateBody("ERP-MISSING");
		missing.remove("gateApproverActor");
		expectError(create(cookie, missing), ErrorCode.GATE_APPROVER_REQUIRED);

		final Map<String, Object> notInvited = validCreateBody("ERP-1");
		notInvited.put("gateApproverActor", "QA");
		expectError(create(cookie, notInvited), ErrorCode.ACTOR_NOT_AVAILABLE);

		final Map<String, Object> pmAsApprover = validCreateBody("ERP-1");
		pmAsApprover.put("gateApproverActor", "PM");
		expectError(create(cookie, pmAsApprover), ErrorCode.GATE_APPROVER_CANNOT_BE_PM);

		// 현업 담당자가 아닌 멤버(개발자)도 승인자가 될 수 있다(요구사항 명세서 3.3 'A(지정 시)').
		final Map<String, Object> developerAsApprover = validCreateBody("ERP-2");
		developerAsApprover.put("gateApproverActor", "DEVELOPER");
		expectError(create(cookie, developerAsApprover), ErrorCode.ACTOR_NOT_AVAILABLE);
	}

	@Test
	@DisplayName("생성 권한 제한이 없어 활성 일반 사용자는 누구나 만들고 PM이 된다. 경영진·비활성 사용자는 403, 시스템 관리자는 404")
	void creationPermission() throws Exception {
		final JsonNode project = readResponse(create(loginAs(outsider), validCreateBody("ERP-1")));
		assertThat(project.get("pms").get(0).get("id").asLong()).isEqualTo(outsider.getId());

		expectError(create(loginAs(itExecutive), validCreateBody("ERP-2")), ErrorCode.PROJECT_CREATION_FORBIDDEN);

		final Cookie leaverCookie = loginAs(developer);
		deactivate(developer);
		// 비활성화된 사용자의 세션은 보안 필터에서 먼저 끊긴다(로그인 상태 재검증).
		create(leaverCookie, validCreateBody("ERP-3")).andExpect(status().is4xxClientError());

		saveUser("admin01", USER_PASSWORD, SystemRole.SYSTEM_ADMIN, null);
		final Cookie admin = loginOk("admin01", USER_PASSWORD);
		expectError(create(admin, validCreateBody("ERP-4")), ErrorCode.NOT_FOUND);
		expectError(getAs(admin, PROJECTS), ErrorCode.NOT_FOUND);

		assertThat(projectRepository.count()).isEqualTo(1);
	}

	@Test
	@DisplayName("주관 부서는 활성 부서여야 한다")
	void departmentMustBeActive() throws Exception {
		final Department closed = saveDepartment("폐지팀", division.getId());
		closed.deactivate();
		departmentRepository.save(closed);
		final Cookie cookie = loginAs(creator);

		final Map<String, Object> inactive = validCreateBody("ERP-1");
		inactive.put("departmentIds", List.of(devTeam.getId(), closed.getId()));
		expectError(create(cookie, inactive), ErrorCode.INVALID_PROJECT_DEPARTMENT);

		final Map<String, Object> missing = validCreateBody("ERP-1");
		missing.put("departmentIds", List.of(999_999L));
		expectError(create(cookie, missing), ErrorCode.INVALID_PROJECT_DEPARTMENT);
	}

	@Test
	@DisplayName("코드 중복 확인: 정규화한 코드와 사용 가능 여부를 주고, 생성할 수 없는 경영진은 403")
	void codeAvailability() throws Exception {
		final Cookie cookie = loginAs(creator);
		getAs(cookie, PROJECTS + "/code-availability?code=erp-1")
			.andExpect(jsonPath("$.response.code").value("ERP-1"))
			.andExpect(jsonPath("$.response.available").value(true));

		createProject(validCreateBody("ERP-1"));
		getAs(cookie, PROJECTS + "/code-availability?code=Erp-1")
			.andExpect(jsonPath("$.response.available").value(false));

		getAs(cookie, PROJECTS + "/code-availability?code=-bad").andExpect(status().isBadRequest());
		getAs(loginAs(outsider), PROJECTS + "/code-availability?code=ERP-2")
			.andExpect(jsonPath("$.response.available").value(true));
		expectError(getAs(loginAs(itExecutive), PROJECTS + "/code-availability?code=ERP-2"), ErrorCode.PROJECT_CREATION_FORBIDDEN);
	}

	@Test
	@DisplayName("생성 선택지: 템플릿 기본값, 단계 없음·폭포수 활성/애자일 비활성, SW 액터 활성·PM 필수, 기능 모듈 선택 가능 운영 방식")
	void creationOptions() throws Exception {
		getAs(loginAs(developer), PROJECTS + "/creation-options")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.templates[0].value").value("EMPTY"))
			.andExpect(jsonPath("$.response.templates[0].defaultMethodology").value("NONE"))
			.andExpect(jsonPath("$.response.templates[1].value").value("IT_PROJECT"))
			.andExpect(jsonPath("$.response.templates[1].defaultMethodology").value("WATERFALL"))
			.andExpect(jsonPath("$.response.templates[0].defaultPhases.length()").value(0))
			.andExpect(jsonPath("$.response.templates[1].defaultPhases.length()").value(5))
			.andExpect(jsonPath("$.response.templates[1].defaultActors.length()").value(4))
			.andExpect(jsonPath("$.response.methodologies[0].value").value("NONE"))
			.andExpect(jsonPath("$.response.methodologies[0].enabled").value(true))
			.andExpect(jsonPath("$.response.methodologies[1].value").value("WATERFALL"))
			.andExpect(jsonPath("$.response.methodologies[1].enabled").value(true))
			.andExpect(jsonPath("$.response.methodologies[2].value").value("AGILE"))
			.andExpect(jsonPath("$.response.methodologies[2].enabled").value(false))
			.andExpect(jsonPath("$.response.departmentTypes[0].value").value("SW"))
			.andExpect(jsonPath("$.response.departmentTypes[0].actors[0].value").value("PM"))
			.andExpect(jsonPath("$.response.departmentTypes[0].actors[0].required").value(true))
			.andExpect(jsonPath("$.response.departmentTypes[0].actors[*].enabled").value(everyItem(is(true))))
			.andExpect(jsonPath("$.response.departmentTypes[1].value").value("MANUFACTURING"))
			.andExpect(jsonPath("$.response.departmentTypes[1].enabled").value(false))
			.andExpect(jsonPath("$.response.departmentTypes[1].actors[*].enabled").value(everyItem(is(false))))
			.andExpect(jsonPath("$.response.features[?(@.value == 'DELIVERABLE')].requiresPhases").value(true))
			.andExpect(jsonPath("$.response.features[?(@.value == 'CALENDAR')].enabled").value(true))
			.andExpect(jsonPath("$.response.features[?(@.value == 'GIT')].enabled").value(false));
	}

	private Map<String, Object> withSingleMember(final String code, final Long userId) {
		final Map<String, Object> body = validCreateBody(code);
		body.put("members", List.of(member(userId, "DEVELOPER")));
		return body;
	}
}
