package org.wonik.aiserver.llm.tool;

/** Agent에 등록하는 도구 이름. 모델이 보내는 이름과 서버 등록 이름이 같아야 실행된다. */
public final class AgentToolNames {

	public static final String SEARCH_KNOWLEDGE = "search_knowledge";
	public static final String SEARCH_NOTES = "search_notes";
	public static final String SEARCH_PROJECT_NOTES = "search_project_notes";
	public static final String SEARCH_TASKS = "search_tasks";
	public static final String SEARCH_CALENDAR = "search_calendar";
	public static final String SEARCH_WORKLOGS = "search_worklogs";
	public static final String SEARCH_PROJECTS = "search_projects";
	public static final String SEARCH_MEETINGS = "search_meetings";
	public static final String READ_DOCUMENT = "read_document";
	public static final String GET_PROJECT_STATUS = "get_project_status";
	public static final String PROPOSE_NOTE_DRAFT = "propose_note_draft";
	public static final String GET_PROJECT_RISKS = "get_project_risks";
	public static final String GET_RISK_RECOMMENDATIONS = "get_risk_recommendations";
	public static final String OPEN_RISK_REPORT = "open_risk_report";

	private AgentToolNames() {
	}
}