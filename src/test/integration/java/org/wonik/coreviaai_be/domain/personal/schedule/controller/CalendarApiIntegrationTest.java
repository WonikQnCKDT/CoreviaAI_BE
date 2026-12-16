package org.wonik.coreviaai_be.domain.personal.schedule.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/**
 * 일정 조회에서 마일스톤과 회의가 제외되는지 HTTP 경계에서 검증한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CalendarApiIntegrationTest extends ProjectApiTestSupport {

	private static final String CALENDAR = "/api/me/calendar";
	private static final String MILESTONES = PROJECTS + "/{projectId}/wbs/milestones";
	private static final String MEETINGS = PROJECTS + "/{projectId}/meetings";
	private static final String HELD_AT = "2026-12-01T01:00:00Z";
	private static final String DAY_FROM = "2026-11-30T15:00:00Z";
	private static final String DAY_TO = "2026-12-01T15:00:00Z";

	private long projectId;
	private Cookie pm;
	private Cookie member;

	@BeforeEach
	void createProject() throws Exception {
		final Map<String, Object> body = validCreateBody("CAL-2026");
		body.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "MEETING"));
		projectId = createProject(body);
		pm = loginAs(creator);
		member = loginAs(developer);
	}

	@Test
	@DisplayName("프로젝트 멤버의 일정에도 마일스톤과 회의는 표시하지 않는다")
	void membersSeeMilestoneAndMeetingItems() throws Exception {
		createMilestone("오픈", "2026-12-01");
		createMeeting("주간 회의", HELD_AT);

		final List<JsonNode> onDay = list(member, DAY_FROM, DAY_TO);
		assertThat(onDay).noneMatch(item -> isType(item, "MILESTONE") || isType(item, "MEETING"));
	}

	@Test
	@DisplayName("마일스톤은 기한일 하루 구간에만 나오고, 전날·다음 날 구간에는 나오지 않는다")
	void milestoneAppearsOnlyOnItsTargetDay() throws Exception {
		createMilestone("오픈", "2026-12-01");

		assertThat(list(member, "2026-11-29T15:00:00Z", DAY_FROM)).noneMatch(item -> isType(item, "MILESTONE"));
		assertThat(list(member, DAY_TO, "2026-12-02T15:00:00Z")).noneMatch(item -> isType(item, "MILESTONE"));
	}

	@Test
	@DisplayName("회의는 조회 구간 경계에서도 표시하지 않는다")
	void meetingPointIsIncludedOnlyWhenInsideRange() throws Exception {
		createMeeting("주간 회의", HELD_AT);

		assertThat(list(member, HELD_AT, "2026-12-01T02:00:00Z")).noneMatch(item -> isType(item, "MEETING"));
		assertThat(list(member, "2026-12-01T01:00:01Z", "2026-12-01T02:00:00Z"))
			.noneMatch(item -> isType(item, "MEETING"));
		assertThat(list(member, "2026-12-01T00:00:00Z", HELD_AT)).noneMatch(item -> isType(item, "MEETING"));
	}

	@Test
	@DisplayName("비멤버는 전사 공개 프로젝트여도 마일스톤과 회의를 보지 못한다")
	void nonMemberDoesNotSeeMilestonesOrMeetings() throws Exception {
		createMilestone("오픈", "2026-12-01");
		createMeeting("주간 회의", HELD_AT);

		final Cookie other = loginAs(outsider);
		assertThat(list(other, DAY_FROM, DAY_TO)).noneMatch(item -> isType(item, "MILESTONE"));
		assertThat(list(other, DAY_FROM, DAY_TO)).noneMatch(item -> isType(item, "MEETING"));
	}

	private long createMilestone(final String name, final String targetDate) throws Exception {
		return readResponse(postJson(MILESTONES.replace("{projectId}", String.valueOf(projectId)), pm,
			body("requestId", newRequestId(), "name", name, "targetDate", targetDate, "taskIds", List.of()))).get("id").asLong();
	}

	private long createMeeting(final String title, final String heldAt) throws Exception {
		final ResultActions actions = postJson(MEETINGS.replace("{projectId}", String.valueOf(projectId)), member,
			body("requestId", UUID.randomUUID().toString(), "title", title, "heldAt", heldAt, "content", null,
				"attendees", List.of(), "decisions", List.of(), "actionItems", List.of()));
		final MvcResult result = actions.andExpect(status().isCreated()).andReturn();
		return jsonMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
			.get("response").get("id").asLong();
	}

	private List<JsonNode> list(final Cookie cookie, final String from, final String to) throws Exception {
		final MvcResult result = getAs(cookie, CALENDAR + "?from={from}&to={to}&size=100", from, to).andReturn();
		return jsonMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
			.get("response").get("items").valueStream().toList();
	}

	private static boolean isType(final JsonNode item, final String source) {
		return source.equals(item.get("source").asString());
	}

}
