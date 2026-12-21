package org.wonik.coreviaai_be.domain.ai.assistant.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.ToolResultLimiter;
import org.wonik.coreviaai_be.domain.ai.assistant.audit.AuditingToolCallback;
import org.wonik.coreviaai_be.domain.ai.assistant.audit.GuardedToolCallback;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.navigation.OpenRiskReportTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.calendar.SearchCalendarTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.document.ReadDocumentTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.knowledge.SearchKnowledgeTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.meeting.SearchMeetingsTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note.SearchNotesTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note.SearchProjectNotesTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project.GetProjectRisksTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project.GetProjectStatusTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project.GetRiskRecommendationsTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project.SearchProjectsTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.task.SearchTasksTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.worklog.SearchWorklogsTool;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.write.note.ProposeNoteDraftTool;

/** {@code @Tool} 메서드를 모델에 넘기기 전에 감사·길이·반복 호출 가드를 씌운다. */
@Component
public class AssistantToolSet {

	private final List<ToolCallback> callbacks;

	public AssistantToolSet(
		final SearchKnowledgeTool knowledge,
		final SearchNotesTool notes,
		final SearchProjectNotesTool projectNotes,
		final SearchTasksTool tasks,
		final SearchCalendarTool calendar,
		final SearchWorklogsTool worklogs,
		final SearchProjectsTool projects,
		final SearchMeetingsTool meetings,
		final ReadDocumentTool readDocument,
		final GetProjectStatusTool projectStatus,
		final GetProjectRisksTool projectRisks,
		final GetRiskRecommendationsTool riskRecommendations,
		final OpenRiskReportTool openRiskReport,
		final ProposeNoteDraftTool proposeNoteDraft,
		final ToolResultLimiter limiter,
		final AuditingToolCallback auditing
	) {
		final List<ToolCallback> guarded = new ArrayList<>();
		for (final ToolCallback callback : ToolCallbacks.from(
			knowledge, notes, projectNotes, tasks, calendar, worklogs, projects, meetings, readDocument, projectStatus, projectRisks, riskRecommendations, openRiskReport, proposeNoteDraft)) {
			guarded.add(new GuardedToolCallback(callback, limiter, auditing));
		}
		this.callbacks = List.copyOf(guarded);
	}

	public List<ToolCallback> callbacks() {
		return callbacks;
	}
}
