package org.wonik.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.wonik.authserver.domain.credential.entity.LocalCredential;
import org.wonik.authserver.domain.credential.repository.LocalCredentialRepository;
import org.wonik.coreviaai_be.domain.organization.department.entity.Department;
import org.wonik.coreviaai_be.domain.organization.department.repository.DepartmentRepository;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcQueue;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditLog;
import org.wonik.global.audit.AuditLogRepository;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.jwt.AuthCookieManager;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 업무 API 통합 테스트 공통: 데이터 초기화, 사용자·부서 준비, 로그인, JSON 요청, 오류 검증.
 * 영역별 지원 클래스(관리자·프로젝트)가 이 클래스를 상속해 영역 전용 준비만 더한다.
 */
public abstract class ApiIntegrationTestSupport {

	protected static final String USER_PASSWORD = "Passw0rd!";

	/**
	 * 재계산 요청 적재는 PostgreSQL 전용 ON CONFLICT 구문을 쓰므로 H2 API 테스트에서는 목으로 대체한다.
	 * 실제 적재 SQL은 RiskRecalcQueueSqlIntegrationTest가 PostgreSQL에서 검증한다.
	 */
	@MockitoBean
	protected RiskRecalcQueue riskRecalcQueue;

	@Autowired
	protected MockMvc mockMvc;
	@Autowired
	protected JsonMapper jsonMapper;
	@Autowired
	protected UserRepository userRepository;
	@Autowired
	protected DepartmentRepository departmentRepository;
	@Autowired
	protected LocalCredentialRepository credentialRepository;
	@Autowired
	protected AuditLogRepository auditLogRepository;
	@Autowired
	protected PasswordEncoder passwordEncoder;
	@Autowired
	protected DatabaseCleaner databaseCleaner;
	@Autowired
	protected InMemoryAuthSessionStore sessionStore;
	@Autowired
	protected MutableClock clock;
	@Autowired
	protected JdbcTemplate jdbcTemplate;

	@BeforeEach
	void resetData() {
		clock.setInstant(TestClockConfig.START);
		sessionStore.clear();
		databaseCleaner.clearAll();
	}

	// ---- 데이터 준비 ----

	/** 비밀번호를 이미 정한(변경 강제 아님) 사용자와 로컬 로그인 정보를 만든다. */
	protected User saveUser(final String loginId, final String password, final SystemRole role, final Long departmentId) {
		final User user = userRepository.save(User.create(loginId, loginId + " 이름", role, departmentId, null));
		final LocalCredential credential = LocalCredential.issue(user.getId(), passwordEncoder.encode(password), clock.instant());
		credential.changePassword(passwordEncoder.encode(password), clock.instant());
		credentialRepository.save(credential);
		return user;
	}

	protected Department saveDepartment(final String name, final Long parentId) {
		return departmentRepository.save(Department.create(parentId, name));
	}

	/**
	 * 테스트 전용 코드 그룹을 만든다. 그룹은 마이그레이션으로만 추가하므로 운영 코드에 생성 기능이 없어 SQL로 넣는다.
	 * 이름은 TEST_로 시작해야 DatabaseCleaner가 지운다.
	 */
	protected void saveTestCodeGroup(final String groupCode) {
		if (!groupCode.startsWith("TEST_")) {
			throw new IllegalArgumentException("테스트 코드 그룹은 TEST_로 시작해야 합니다: " + groupCode);
		}
		jdbcTemplate.update(
			"INSERT INTO code_groups (group_code, label_key, created_at, updated_at) VALUES (?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
			groupCode, "codeGroup." + groupCode
		);
	}

	/**
	 * 테스트 전용 코드 그룹에 코드를 넣는다. 코드 추가·사용 여부 변경은 마이그레이션으로만 하므로(FR-ADM-07) 운영 코드에 기능이 없어 SQL로 넣는다.
	 */
	protected void saveTestCode(final String groupCode, final String code, final int sortOrder, final boolean active) {
		if (!groupCode.startsWith("TEST_")) {
			throw new IllegalArgumentException("테스트 코드 그룹은 TEST_로 시작해야 합니다: " + groupCode);
		}
		jdbcTemplate.update(
			"INSERT INTO codes (group_id, code, label_key, sort_order, active, created_at, updated_at) "
				+ "SELECT id, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP FROM code_groups WHERE group_code = ?",
			code, "code." + groupCode + "." + code, sortOrder, active, groupCode
		);
	}

	protected User findUser(final Long userId) {
		return userRepository.findById(userId).orElseThrow();
	}

	protected List<AuditLog> auditLogs(final AuditAction action) {
		return auditLogRepository.findAll().stream()
			.filter(log -> log.getAction() == action)
			.toList();
	}

	// ---- 요청 ----

	protected ResultActions login(final String loginId, final String password) throws Exception {
		return postJson("/api/auth/login", null, body("loginId", loginId, "password", password));
	}

	protected Cookie loginOk(final String loginId, final String password) throws Exception {
		final MvcResult result = login(loginId, password).andExpect(status().isOk()).andReturn();
		final String value = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE).stream()
			.filter(header -> header.startsWith(AuthCookieManager.ACCESS_TOKEN_COOKIE + "="))
			.map(header -> header.substring(AuthCookieManager.ACCESS_TOKEN_COOKIE.length() + 1, header.indexOf(';')))
			.findFirst()
			.orElseThrow(() -> new AssertionError("AccessToken 쿠키가 발급되지 않았습니다"));
		return new Cookie(AuthCookieManager.ACCESS_TOKEN_COOKIE, value);
	}

	protected ResultActions getAs(final Cookie cookie, final String url, final Object... uriVariables) throws Exception {
		return mockMvc.perform(withCookie(get(url, uriVariables), cookie));
	}

	protected ResultActions postJson(final String url, final Cookie cookie, final Map<String, Object> body) throws Exception {
		return mockMvc.perform(withCookie(post(url), cookie)
			.contentType(MediaType.APPLICATION_JSON)
			.content(jsonMapper.writeValueAsString(body)));
	}

	protected ResultActions patchJson(
		final Cookie cookie,
		final Map<String, Object> body,
		final String url,
		final Object... uriVariables
	) throws Exception {
		return mockMvc.perform(withCookie(patch(url, uriVariables), cookie)
			.contentType(MediaType.APPLICATION_JSON)
			.content(jsonMapper.writeValueAsString(body)));
	}

	protected ResultActions putJson(
		final Cookie cookie,
		final Map<String, Object> body,
		final String url,
		final Object... uriVariables
	) throws Exception {
		return mockMvc.perform(withCookie(put(url, uriVariables), cookie)
			.contentType(MediaType.APPLICATION_JSON)
			.content(jsonMapper.writeValueAsString(body)));
	}

	protected ResultActions deleteAs(final Cookie cookie, final String url, final Object... uriVariables) throws Exception {
		return mockMvc.perform(withCookie(delete(url, uriVariables), cookie));
	}

	/** 생성 요청 본문에 새 requestId를 붙인다. 재전송 테스트는 requestId를 직접 지정한다. */
	protected static Map<String, Object> withRequestId(final Map<String, Object> body) {
		final Map<String, Object> withId = new LinkedHashMap<>();
		withId.put("requestId", UUID.randomUUID());
		withId.putAll(body);
		return withId;
	}

	/** null 값을 넣을 수 있는 요청 본문(Map.of는 null을 허용하지 않는다). 키·값을 번갈아 넘긴다. */
	protected static String newRequestId() {
		return UUID.randomUUID().toString();
	}

	protected static Map<String, Object> body(final Object... keyValues) {
		final Map<String, Object> body = new LinkedHashMap<>();
		for (int i = 0; i < keyValues.length; i += 2) {
			body.put((String)keyValues[i], keyValues[i + 1]);
		}
		return body;
	}

	protected void expectError(final ResultActions actions, final ErrorCode errorCode) throws Exception {
		actions
			.andExpect(status().is(errorCode.getStatus()))
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value(errorCode.name()))
			.andExpect(jsonPath("$.error.status").value(errorCode.getStatus()))
			.andExpect(jsonPath("$.error.message").value(errorCode.getMessage()));
	}

	protected JsonNode readResponse(final ResultActions actions) throws Exception {
		final MvcResult result = actions.andExpect(status().isOk()).andReturn();
		return jsonMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("response");
	}

	private static MockHttpServletRequestBuilder withCookie(final MockHttpServletRequestBuilder builder, final Cookie cookie) {
		return cookie == null ? builder : builder.cookie(cookie);
	}
}
