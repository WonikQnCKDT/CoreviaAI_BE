package org.wonik.coreviaai_be.domain.system.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.organization.department.entity.Department;
import org.wonik.coreviaai_be.domain.knowledge.policy.KnowledgeHubAdminPolicy;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditLog;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.support.TestClockConfig;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/**
 * FR-ADM-02 사용자 관리 인수 기준을 HTTP 경계에서 검증한다.
 * 사용자 추가·비활성화, 부서·역할 변경, 비활성 사용자 로그인 차단, 프로젝트 생성 권한, 변경 이력(감사 로그), 커서 목록.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminUserApiIntegrationTest extends AdminApiTestSupport {

	private static final String USERS = "/api/admin/users";

	private Department devTeam;

	@Autowired
	private KnowledgeHubAdminPolicy knowledgeHubAdminPolicy;

	@BeforeEach
	void setUpDepartment() {
		devTeam = saveDepartment("개발팀", null);
	}

	// ---- 권한 ----

	@Test
	@DisplayName("일반 사용자가 관리자 API를 호출하면 존재를 숨기고 404")
	void nonAdminGetsNotFound() throws Exception {
		saveUser("user01", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		final Cookie user = loginOk("user01", USER_PASSWORD);

		expectError(getAs(user, USERS), ErrorCode.NOT_FOUND);
		expectError(postJson(USERS, user, createBody("user02", SystemRole.USER, devTeam.getId())), ErrorCode.NOT_FOUND);
	}

	// ---- 사용자 추가 ----

	@Test
	@DisplayName("사용자 추가 응답에 임시 비밀번호가 1회 포함되고, 이 비밀번호로 바로 로그인할 수 있다")
	void createUserThenIssuePassword() throws Exception {
		final JsonNode created = readResponse(postJson(USERS, adminCookie, body(
			"loginId", "hong.gd",
			"name", " 홍길동 ",
			"systemRole", "USER",
			"departmentId", devTeam.getId(),
			"jobTitle", "백엔드 개발"
		)).andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store"))));

		assertThat(created.get("loginId").asString()).isEqualTo("hong.gd");
		assertThat(created.get("name").asString()).isEqualTo("홍길동");
		assertThat(created.get("status").asString()).isEqualTo("ACTIVE");
		assertThat(created.get("departmentName").asString()).isEqualTo("개발팀");
		assertThat(created.has("canCreateProject")).as("최종안에서 생성 권한 필드는 폐지됐다").isFalse();

		final String initialPassword = created.get("temporaryPassword").asString();
		assertThat(initialPassword).isNotBlank();

		// 생성 직후 발급된 임시 비밀번호로 바로 로그인할 수 있으며, 첫 로그인 시 비밀번호 변경이 필요하다
		login("hong.gd", initialPassword)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.mustChangePassword").value(true));

		// 조회 응답에는 임시 비밀번호를 다시 노출하지 않는다
		final long userId = created.get("id").asLong();
		final JsonNode fetched = readResponse(getAs(adminCookie, USERS + "/" + userId));
		assertThat(fetched.has("temporaryPassword")).isFalse();

		// 이후 비밀번호 초기화를 호출하면 새 임시 비밀번호가 발급된다
		final JsonNode reset = readResponse(
			mockMvc.perform(post("/api/admin/users/{id}/password-reset", userId).cookie(adminCookie))
		);
		login("hong.gd", reset.get("temporaryPassword").asString())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.mustChangePassword").value(true));

		final List<AuditLog> createdLogs = auditLogs(AuditAction.USER_CREATED);
		assertThat(createdLogs).hasSize(1);
		final AuditLog createdLog = createdLogs.get(0);
		assertThat(createdLog.getActorUserId()).isEqualTo(adminId);
		assertThat(createdLog.getTargetType()).isEqualTo(AuditTargetType.USER);
		assertThat(createdLog.getTargetId()).isEqualTo(userId);
		assertThat(createdLog.getIpAddress()).isNotBlank();
		assertThat(createdLog.getDetails()).doesNotContain(initialPassword);
		// 기록 시각은 주입된 Clock(UTC instant)을 따른다
		assertThat(createdLog.getOccurredAt()).isEqualTo(TestClockConfig.START);

		// 비밀번호 초기화도 행위자·대상과 함께 남고, 임시 비밀번호는 기록하지 않는다
		final List<AuditLog> resetLogs = auditLogs(AuditAction.PASSWORD_RESET);
		assertThat(resetLogs).hasSize(1);
		assertThat(resetLogs.get(0).getActorUserId()).isEqualTo(adminId);
		assertThat(resetLogs.get(0).getTargetId()).isEqualTo(userId);
		assertThat(resetLogs.get(0).getIpAddress()).isNotBlank();
		assertThat(resetLogs.get(0).getDetails()).isNull();
	}

	@Test
	@DisplayName("같은 추가 요청을 다시 보내면 409 DUPLICATE_LOGIN_ID로 끝나고 계정은 하나만 생긴다")
	void resentCreateRequestIsRejected() throws Exception {
		final Map<String, Object> request = createBody("user01", SystemRole.USER, devTeam.getId());

		postJson(USERS, adminCookie, request).andExpect(status().isOk());
		expectError(postJson(USERS, adminCookie, request), ErrorCode.DUPLICATE_LOGIN_ID);
		assertThat(userRepository.findAll()).filteredOn(user -> user.getLoginId().equals("user01")).hasSize(1);
		assertThat(auditLogs(AuditAction.USER_CREATED)).hasSize(1);
	}

	@Test
	@DisplayName("시스템 관리자가 아니면 부서가 필수이고, 시스템 관리자는 부서 없이 추가할 수 있다")
	void departmentRequiredExceptAdmin() throws Exception {
		expectError(
			postJson(USERS, adminCookie, createBody("user01", SystemRole.USER, null)),
			ErrorCode.DEPARTMENT_REQUIRED
		);
		expectError(
			postJson(USERS, adminCookie, createBody("exec01", SystemRole.EXECUTIVE, null)),
			ErrorCode.DEPARTMENT_REQUIRED
		);
		postJson(USERS, adminCookie, createBody("admin02", SystemRole.SYSTEM_ADMIN, null)).andExpect(status().isOk());
	}

	@Test
	@DisplayName("없는 부서는 404, 비활성 부서에는 배치할 수 없다(400). 실패한 요청은 계정도 이력도 남기지 않는다")
	void departmentMustExistAndBeActive() throws Exception {
		final Department closed = saveDepartment("폐지팀", null);
		closed.deactivate();
		departmentRepository.save(closed);

		expectError(
			postJson(USERS, adminCookie, createBody("user01", SystemRole.USER, 999_999L)),
			ErrorCode.DEPARTMENT_NOT_FOUND
		);
		expectError(
			postJson(USERS, adminCookie, createBody("user01", SystemRole.USER, closed.getId())),
			ErrorCode.DEPARTMENT_INACTIVE
		);
		assertThat(userRepository.existsByLoginId("user01")).isFalse();
		assertThat(auditLogs(AuditAction.USER_CREATED)).isEmpty();
	}

	@Test
	@DisplayName("입력값 형식 오류는 저장하지 않고 400")
	void invalidInput() throws Exception {
		postJson(USERS, adminCookie, createBody("공백 있는 아이디", SystemRole.USER, devTeam.getId()))
			.andExpect(status().isBadRequest());
		postJson(USERS, adminCookie, body("loginId", "user01", "name", "", "systemRole", "USER"))
			.andExpect(status().isBadRequest());
		assertThat(userRepository.existsByLoginId("user01")).isFalse();
	}

	// ---- 비활성화·로그인 차단 ----

	@Test
	@DisplayName("비활성화하면 기존 세션이 끊기고 로그인이 차단되며, 다시 활성화하면 로그인할 수 있다")
	void deactivateBlocksLogin() throws Exception {
		final User user = saveUser("user01", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		final Cookie userCookie = loginOk("user01", USER_PASSWORD);

		patchJson(adminCookie, body("status", "INACTIVE"), USERS + "/{id}/status", user.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.status").value("INACTIVE"));

		expectError(getAs(userCookie, "/api/auth/me"), ErrorCode.SESSION_EXPIRED);
		expectError(login("user01", USER_PASSWORD), ErrorCode.ACCOUNT_DISABLED);
		assertThat(auditLogs(AuditAction.USER_DEACTIVATED)).hasSize(1);

		patchJson(adminCookie, body("status", "ACTIVE"), USERS + "/{id}/status", user.getId())
			.andExpect(status().isOk());
		login("user01", USER_PASSWORD).andExpect(status().isOk());
		assertThat(auditLogs(AuditAction.USER_ACTIVATED)).hasSize(1);
	}

	@Test
	@DisplayName("소속 부서가 비활성이면 다시 활성화할 수 없다")
	void cannotActivateIntoInactiveDepartment() throws Exception {
		final User user = saveUser("user01", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		user.deactivate();
		userRepository.save(user);
		devTeam.deactivate();
		departmentRepository.save(devTeam);

		expectError(
			patchJson(adminCookie, body("status", "ACTIVE"), USERS + "/{id}/status", user.getId()),
			ErrorCode.DEPARTMENT_INACTIVE
		);
	}

	// ---- 역할 변경 ----

	@Test
	@DisplayName("시스템 관리자가 기존 시스템 역할을 유지한 채 지식 허브 관리자 역할을 지정·해제하고 이력을 남긴다")
	void changeKnowledgeHubAdminRole() throws Exception {
		final User user = saveUser("hub01", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		assertHubReviewDenied(adminId);
		assertHubReviewDenied(user.getId());

		patchJson(adminCookie, body("roles", List.of("KNOWLEDGE_HUB_ADMIN")),
			USERS + "/{id}/additional-roles", user.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.systemRole").value("USER"))
			.andExpect(jsonPath("$.response.additionalRoles[0]").value("KNOWLEDGE_HUB_ADMIN"));
		patchJson(adminCookie, body("roles", List.of("KNOWLEDGE_HUB_ADMIN")),
			USERS + "/{id}/additional-roles", user.getId()).andExpect(status().isOk());

		getAs(adminCookie, USERS + "/{id}", user.getId())
			.andExpect(jsonPath("$.response.additionalRoles[0]").value("KNOWLEDGE_HUB_ADMIN"));
		getAs(adminCookie, USERS + "?keyword=hub01")
			.andExpect(jsonPath("$.response.items[0].additionalRoles[0]").value("KNOWLEDGE_HUB_ADMIN"));
		knowledgeHubAdminPolicy.requireKnowledgeHubAdmin(user.getId());

		patchJson(adminCookie, body("roles", List.of()), USERS + "/{id}/additional-roles", user.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.additionalRoles").isEmpty());
		assertHubReviewDenied(user.getId());

		getAs(adminCookie, USERS + "/{id}/histories", user.getId())
			.andExpect(jsonPath("$.response.items[0].action").value("USER_ADDITIONAL_ROLES_CHANGED"))
			.andExpect(jsonPath("$.response.items[0].details.additionalRoles.before[0]").value("KNOWLEDGE_HUB_ADMIN"))
			.andExpect(jsonPath("$.response.items[0].details.additionalRoles.after").isEmpty())
			.andExpect(jsonPath("$.response.items[1].details.additionalRoles.before").isEmpty())
			.andExpect(jsonPath("$.response.items[1].details.additionalRoles.after[0]").value("KNOWLEDGE_HUB_ADMIN"));

		final List<AuditLog> logs = auditLogs(AuditAction.USER_ADDITIONAL_ROLES_CHANGED);
		assertThat(logs).hasSize(2);
		assertThat(logs).allSatisfy(log -> {
			assertThat(log.getActorUserId()).isEqualTo(adminId);
			assertThat(log.getTargetId()).isEqualTo(user.getId());
			assertThat(log.getDetails()).contains("additionalRoles");
		});
	}

	private void assertHubReviewDenied(final Long userId) {
		assertThatThrownBy(() -> knowledgeHubAdminPolicy.requireKnowledgeHubAdmin(userId))
			.isInstanceOfSatisfying(CustomException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.KNOWLEDGE_HUB_ADMIN_REQUIRED));
	}

	@Test
	@DisplayName("일반 사용자는 추가 역할 관리 API의 존재를 알 수 없고 잘못된 역할 값은 저장되지 않는다")
	void additionalRoleBoundaryIsProtected() throws Exception {
		final User target = saveUser("hub02", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		final User caller = saveUser("caller", USER_PASSWORD, SystemRole.USER, devTeam.getId());

		expectError(patchJson(loginOk(caller.getLoginId(), USER_PASSWORD),
			body("roles", List.of("KNOWLEDGE_HUB_ADMIN")), USERS + "/{id}/additional-roles", target.getId()),
			ErrorCode.NOT_FOUND);
		patchJson(adminCookie, body("roles", List.of("UNKNOWN")),
			USERS + "/{id}/additional-roles", target.getId()).andExpect(status().isBadRequest());
		patchJson(adminCookie, body(), USERS + "/{id}/additional-roles", target.getId())
			.andExpect(status().isBadRequest());
		assertThat(auditLogs(AuditAction.USER_ADDITIONAL_ROLES_CHANGED)).isEmpty();
	}

	@Test
	void inactiveSystemAdministratorCannotChangeAdditionalRolesWithAnExistingSession() throws Exception {
		final User target = saveUser("hub03", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		final User admin = findUser(adminId);
		admin.deactivate();
		userRepository.saveAndFlush(admin);

		expectError(patchJson(adminCookie, body("roles", List.of("KNOWLEDGE_HUB_ADMIN")),
			USERS + "/{id}/additional-roles", target.getId()), ErrorCode.NOT_FOUND);
		assertThat(auditLogs(AuditAction.USER_ADDITIONAL_ROLES_CHANGED)).isEmpty();
	}

	@Test
	@DisplayName("역할을 바꾸면 기존 세션이 끊기고 역할 변경이 감사 로그에 남는다")
	void changeRoleTerminatesSession() throws Exception {
		final User user = saveUser("user01", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		final Cookie userCookie = loginOk("user01", USER_PASSWORD);

		patchJson(adminCookie, body("systemRole", "EXECUTIVE"), USERS + "/{id}/system-role", user.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.systemRole").value("EXECUTIVE"));

		expectError(getAs(userCookie, "/api/auth/me"), ErrorCode.SESSION_EXPIRED);
		login("user01", USER_PASSWORD)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.systemRole").value("EXECUTIVE"));

		final AuditLog roleLog = auditLogs(AuditAction.USER_ROLE_CHANGED).get(0);
		final JsonNode details = jsonMapper.readTree(roleLog.getDetails());
		assertThat(details.get("systemRole").get("before").asString()).isEqualTo("USER");
		assertThat(details.get("systemRole").get("after").asString()).isEqualTo("EXECUTIVE");
		assertThat(details.has("canCreateProject")).isFalse();
	}

	@Test
	@DisplayName("부서가 없는 시스템 관리자는 부서를 먼저 지정해야 다른 역할로 바꿀 수 있다")
	void demotingAdminRequiresDepartment() throws Exception {
		final User admin2 = saveUser("admin02", ADMIN_PASSWORD, SystemRole.SYSTEM_ADMIN, null);

		expectError(
			patchJson(adminCookie, body("systemRole", "USER"), USERS + "/{id}/system-role", admin2.getId()),
			ErrorCode.DEPARTMENT_REQUIRED
		);
	}

	@Test
	@DisplayName("본인 계정의 역할·상태는 바꿀 수 없다")
	void cannotChangeOwnAccount() throws Exception {
		expectError(
			patchJson(adminCookie, body("systemRole", "USER"), USERS + "/{id}/system-role", adminId),
			ErrorCode.CANNOT_CHANGE_OWN_ACCOUNT
		);
		expectError(
			patchJson(adminCookie, body("status", "INACTIVE"), USERS + "/{id}/status", adminId),
			ErrorCode.CANNOT_CHANGE_OWN_ACCOUNT
		);
	}

	@Test
	@DisplayName("다른 활성 관리자가 남지 않으면 관리자를 비활성화·강등할 수 없다(409 LAST_SYSTEM_ADMIN)")
	void lastActiveAdminIsProtected() throws Exception {
		final User admin2 = saveUser("admin02", ADMIN_PASSWORD, SystemRole.SYSTEM_ADMIN, devTeam.getId());
		// 요청한 관리자 계정이 다른 경로로 막 비활성화된 상황(세션은 아직 남음)을 만든다
		final User admin1 = findUser(adminId);
		admin1.deactivate();
		userRepository.save(admin1);

		expectError(
			patchJson(adminCookie, body("status", "INACTIVE"), USERS + "/{id}/status", admin2.getId()),
			ErrorCode.LAST_SYSTEM_ADMIN
		);
		expectError(
			patchJson(adminCookie, body("systemRole", "USER"), USERS + "/{id}/system-role", admin2.getId()),
			ErrorCode.LAST_SYSTEM_ADMIN
		);
		assertThat(findUser(admin2.getId()).isActive()).isTrue();
	}

	// ---- 프로젝트 생성 권한(폐지) ----

	@Test
	@DisplayName("프로젝트 생성 권한 부여 API는 폐지됐다(최종안 3.1: 생성 권한 제한 없음)")
	void projectCreationPermissionApiRemoved() throws Exception {
		final User user = saveUser("user01", USER_PASSWORD, SystemRole.USER, devTeam.getId());

		// 매핑된 핸들러가 없어 4xx로 끝난다(엔드포인트 제거 확인).
		patchJson(adminCookie, body("enabled", true), USERS + "/{id}/project-creation", user.getId())
			.andExpect(status().is4xxClientError());
	}

	@Test
	@DisplayName("이전 FE가 canCreateProject를 보내도 무시하고 사용자를 추가한다")
	void legacyCanCreateProjectFieldIgnored() throws Exception {
		postJson(USERS, adminCookie, body(
			"loginId", "exec02", "name", "경영진", "systemRole", "EXECUTIVE",
			"departmentId", devTeam.getId(), "canCreateProject", true
		)).andExpect(status().isOk());
	}

	// ---- 프로필 변경·이력 ----

	@Test
	@DisplayName("이름·부서·직무를 바꾸면 변경 전·후 값과 변경자가 이력에 남고, 같은 값이면 이력이 남지 않는다")
	void updateProfileRecordsHistory() throws Exception {
		final Department qaTeam = saveDepartment("품질팀", null);
		final User user = saveUser("user01", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		final Map<String, Object> changeBody = body("name", "새 이름", "departmentId", qaTeam.getId(), "jobTitle", "QA");

		patchJson(adminCookie, changeBody, USERS + "/{id}", user.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.departmentName").value("품질팀"))
			.andExpect(jsonPath("$.response.jobTitle").value("QA"));
		patchJson(adminCookie, changeBody, USERS + "/{id}", user.getId()).andExpect(status().isOk());

		getAs(adminCookie, USERS + "/{id}/histories", user.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.response.items.length()").value(1))
			.andExpect(jsonPath("$.response.items[0].action").value("USER_PROFILE_CHANGED"))
			.andExpect(jsonPath("$.response.items[0].actorUserId").value(adminId))
			.andExpect(jsonPath("$.response.items[0].actorName").value(ADMIN_ID + " 이름"))
			.andExpect(jsonPath("$.response.items[0].details.departmentId.before").value(devTeam.getId()))
			.andExpect(jsonPath("$.response.items[0].details.departmentId.after").value(qaTeam.getId()))
			.andExpect(jsonPath("$.response.items[0].details.jobTitle.before").doesNotExist())
			.andExpect(jsonPath("$.response.hasNext").value(false));
	}

	@Test
	@DisplayName("일반 사용자의 부서를 비울 수 없다")
	void cannotClearDepartmentOfUser() throws Exception {
		final User user = saveUser("user01", USER_PASSWORD, SystemRole.USER, devTeam.getId());

		expectError(
			patchJson(adminCookie, body("name", "이름", "departmentId", null, "jobTitle", null), USERS + "/{id}", user.getId()),
			ErrorCode.DEPARTMENT_REQUIRED
		);
	}

	@Test
	@DisplayName("없는 사용자는 404 USER_NOT_FOUND")
	void unknownUser() throws Exception {
		expectError(getAs(adminCookie, USERS + "/{id}", 999_999L), ErrorCode.USER_NOT_FOUND);
		expectError(getAs(adminCookie, USERS + "/{id}/histories", 999_999L), ErrorCode.USER_NOT_FOUND);
	}

	// ---- 목록(커서) ----

	@Test
	@DisplayName("목록은 id 내림차순 커서 페이지로 조회하고, nextCursor로 다음 페이지를 이어서 받는다")
	void listWithCursor() throws Exception {
		final Long first = saveUser("user01", USER_PASSWORD, SystemRole.USER, devTeam.getId()).getId();
		final Long second = saveUser("user02", USER_PASSWORD, SystemRole.USER, devTeam.getId()).getId();
		final Long third = saveUser("user03", USER_PASSWORD, SystemRole.USER, devTeam.getId()).getId();

		final JsonNode page1 = readResponse(getAs(adminCookie, USERS + "?size=2&systemRole=USER"));
		assertThat(ids(page1)).containsExactly(third, second);
		assertThat(page1.get("hasNext").asBoolean()).isTrue();

		final String cursor = page1.get("nextCursor").asString();
		final JsonNode page2 = readResponse(getAs(adminCookie, USERS + "?size=2&systemRole=USER&cursor=" + cursor));
		assertThat(ids(page2)).containsExactly(first);
		assertThat(page2.get("hasNext").asBoolean()).isFalse();
		final JsonNode nextCursor = page2.get("nextCursor");
		assertThat(nextCursor == null || nextCursor.isNull()).isTrue();
	}

	@Test
	@DisplayName("부서·상태·키워드(아이디·이름 부분 일치) 조건으로 거른다")
	void listWithFilters() throws Exception {
		final Department qaTeam = saveDepartment("품질팀", null);
		saveUser("dev.kim", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		final User qa = saveUser("qa.lee", USER_PASSWORD, SystemRole.USER, qaTeam.getId());
		final User inactive = saveUser("dev.park", USER_PASSWORD, SystemRole.USER, devTeam.getId());
		inactive.deactivate();
		userRepository.save(inactive);

		assertThat(ids(readResponse(getAs(adminCookie, USERS + "?departmentId=" + qaTeam.getId()))))
			.containsExactly(qa.getId());
		assertThat(ids(readResponse(getAs(adminCookie, USERS + "?status=INACTIVE"))))
			.containsExactly(inactive.getId());
		assertThat(readResponse(getAs(adminCookie, USERS + "?keyword=DEV")).get("items")).hasSize(2);
		// LIKE 특수문자는 문자 그대로 찾는다
		assertThat(readResponse(getAs(adminCookie, USERS + "?keyword=%25")).get("items")).isEmpty();
	}

	@Test
	@DisplayName("잘못된 커서는 400 INVALID_CURSOR, 범위를 벗어난 size는 400")
	void invalidCursorOrSize() throws Exception {
		expectError(getAs(adminCookie, USERS + "?cursor=not-a-cursor"), ErrorCode.INVALID_CURSOR);
		getAs(adminCookie, USERS + "?size=0").andExpect(status().isBadRequest());
		getAs(adminCookie, USERS + "?size=101").andExpect(status().isBadRequest());
		getAs(adminCookie, USERS + "?status=UNKNOWN").andExpect(status().isBadRequest());
	}

	// ---- helpers ----

	private static Map<String, Object> createBody(final String loginId, final SystemRole role, final Long departmentId) {
		return body("loginId", loginId, "name", loginId + " 이름", "systemRole", role.name(), "departmentId", departmentId);
	}

	private static List<Long> ids(final JsonNode page) {
		final List<Long> ids = new ArrayList<>();
		page.get("items").forEach(item -> ids.add(item.get("id").asLong()));
		return ids;
	}
}
