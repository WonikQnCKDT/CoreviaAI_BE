package org.wonik.coreviaai_be.domain.management.report.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.issue.entity.Issue;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueSeverity;
import org.wonik.coreviaai_be.domain.feature.issue.repository.IssueRepository;
import org.wonik.coreviaai_be.domain.project.entity.ProjectPhase;
import org.wonik.coreviaai_be.domain.project.entity.type.PhaseStatus;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse.IssueLine;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse.MilestoneLine;
import org.wonik.coreviaai_be.domain.management.report.dto.response.WeeklyReportResponse.TaskLine;
import org.wonik.coreviaai_be.domain.management.report.service.WeeklyReportNarrator.Narrative;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskAnalysisRun;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskDetectionType;
import org.wonik.coreviaai_be.domain.management.risk.entity.type.RiskRunStatus;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskAnalysisRunRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskDetectionRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.MilestoneRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;
import org.wonik.coreviaai_be.domain.management.worklog.repository.WorklogRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * PM이 요청할 때만 주간 리포트 초안을 만든다(FR-RPT-01). 수치는 저장 데이터를 세고, 문장만 AI에 맡긴다.
 * 초안 본문과 업무일지 원문은 감사 로그에 남기지 않는다.
 */
@Service
@RequiredArgsConstructor
public class WeeklyReportService {

	static final int MAX_SPAN_DAYS = 30;
	private static final int LIST_LIMIT = 20;
	private static final int PROMPT_ITEMS = 8;
	private static final int WORKLOG_SNIPPET = 300;

	private final ProjectAccessPolicy accessPolicy;
	private final WbsTaskRepository taskRepository;
	private final MilestoneRepository milestoneRepository;
	private final IssueRepository issueRepository;
	private final ProjectPhaseRepository phaseRepository;
	private final WorklogRepository worklogRepository;
	private final RiskAnalysisRunRepository runRepository;
	private final RiskDetectionRepository detectionRepository;
	private final WeeklyReportNarrator narrator;
	private final AuditLogger auditLogger;

	@Transactional
	public WeeklyReportResponse draft(
		final Long viewerId,
		final Long projectId,
		final LocalDate start,
		final LocalDate end,
		final AuditActor actor
	) {
		accessPolicy.getManagedProject(viewerId, projectId);
		if (start == null || end == null || end.isBefore(start) || ChronoUnit.DAYS.between(start, end) > MAX_SPAN_DAYS) {
			throw new CustomException(ErrorCode.WEEKLY_REPORT_RANGE_INVALID);
		}
		final LocalDate nextWeekEnd = end.plusDays(7);
		final List<WbsTask> tasks = taskRepository.findAllByProjectIdOrderBySortOrderAscIdAsc(projectId);
		final Set<Long> parents = new HashSet<>();
		for (final WbsTask task : tasks) {
			if (task.getParentTaskId() != null) {
				parents.add(task.getParentTaskId());
			}
		}
		final List<WbsTask> leaves = tasks.stream().filter(task -> !parents.contains(task.getId())).toList();
		final List<TaskLine> done = new ArrayList<>();
		final List<TaskLine> inProgress = new ArrayList<>();
		final List<TaskLine> nextWeek = new ArrayList<>();
		int progressSum = 0;
		for (final WbsTask task : leaves) {
			progressSum += task.getProgress();
			if (inRange(task.getEndDate(), start, end) && task.getStatus() == WbsTaskStatus.DONE && done.size() < LIST_LIMIT) {
				done.add(line(task));
			} else if (inRange(task.getEndDate(), start, end) && task.getStatus() != WbsTaskStatus.DONE && inProgress.size() < LIST_LIMIT) {
				inProgress.add(line(task));
			} else if (task.getEndDate() != null && task.getEndDate().isAfter(end) && !task.getEndDate().isAfter(nextWeekEnd)
				&& task.getStatus() != WbsTaskStatus.DONE && nextWeek.size() < LIST_LIMIT) {
				nextWeek.add(line(task));
			}
		}
		final int progress = leaves.isEmpty() ? 0 : Math.round(progressSum / (float) leaves.size());
		final List<MilestoneLine> milestones = milestoneRepository.findAllByProjectIdOrderByTargetDateAscIdAsc(projectId).stream()
			.filter(milestone -> inRange(milestone.getTargetDate(), start, nextWeekEnd))
			.limit(LIST_LIMIT)
			.map(milestone -> new MilestoneLine(milestone.getId(), milestone.getName(), milestone.getTargetDate()))
			.toList();
		final List<Issue> openIssues = issueRepository.findOpen(projectId, PageRequest.of(0, LIST_LIMIT));
		final List<IssueLine> issues = openIssues.stream()
			.map(issue -> new IssueLine(issue.getId(), issue.getTitle(), issue.getSeverity().name(), issue.getStatus().name()))
			.toList();
		final String phaseName = phaseRepository.findAllByProjectIdOrderByPhaseOrder(projectId).stream()
			.filter(phase -> phase.getStatus() == PhaseStatus.IN_PROGRESS)
			.map(ProjectPhase::getName)
			.findFirst()
			.orElse("");
		final List<Worklog> worklogs = worklogRepository.findProjectNotes(projectId, start, end);
		final int delayCount = count(projectId, RiskDetectionType.DELAY);
		final int bottleneckCount = count(projectId, RiskDetectionType.BOTTLENECK);
		final int overloadCount = count(projectId, RiskDetectionType.OVERLOAD);
		final List<String> fallbackRequests = fallbackRequests(delayCount, openIssues, nextWeek.isEmpty());
		final Narrative narrative = narrator.narrate(prompt(start, end, progress, phaseName, done, inProgress, nextWeek,
			milestones, issues, delayCount, bottleneckCount, overloadCount, worklogs)).orElse(null);
		auditLogger.record(actor, AuditAction.AI_WEEKLY_REPORT_REQUESTED, AuditTargetType.PROJECT, projectId,
			AuditChanges.create()
				.value("startDate", start.toString())
				.value("endDate", end.toString())
				.value("draftReady", narrative != null));
		return new WeeklyReportResponse(
			start,
			end,
			progress,
			phaseName,
			List.copyOf(done),
			List.copyOf(inProgress),
			List.copyOf(nextWeek),
			milestones,
			issues,
			delayCount,
			bottleneckCount,
			overloadCount,
			worklogs.size(),
			narrative == null ? null : narrative.summary(),
			narrative == null || narrative.requests().isEmpty() ? fallbackRequests : narrative.requests()
		);
	}

	private int count(final Long projectId, final RiskDetectionType type) {
		final RiskAnalysisRun run = runRepository.findFirstByStatusOrderByRunDateDesc(RiskRunStatus.SUCCEEDED).orElse(null);
		if (run == null) {
			return 0;
		}
		return detectionRepository.findAllByRunIdAndProjectIdAndDetectionTypeOrderByTargetIdAsc(run.getId(), projectId, type).size();
	}

	private static List<String> fallbackRequests(final int delayCount, final List<Issue> issues, final boolean nextWeekEmpty) {
		final List<String> requests = new ArrayList<>();
		if (delayCount > 0) {
			requests.add("지연 " + delayCount + "건의 일정을 조정해 주세요.");
		}
		if (issues.stream().anyMatch(issue -> issue.getSeverity() == IssueSeverity.CRITICAL || issue.getSeverity() == IssueSeverity.MAJOR)) {
			requests.add("심각도가 높은 이슈의 담당과 기한을 확인해 주세요.");
		}
		if (nextWeekEmpty) {
			requests.add("차주 계획 업무가 비어 있습니다.");
		}
		if (requests.isEmpty()) {
			requests.add("특이 요청사항이 없습니다.");
		}
		return List.copyOf(requests);
	}

	private static String prompt(
		final LocalDate start,
		final LocalDate end,
		final int progress,
		final String phaseName,
		final List<TaskLine> done,
		final List<TaskLine> inProgress,
		final List<TaskLine> nextWeek,
		final List<MilestoneLine> milestones,
		final List<IssueLine> issues,
		final int delayCount,
		final int bottleneckCount,
		final int overloadCount,
		final List<Worklog> worklogs
	) {
		final StringBuilder text = new StringBuilder();
		text.append("기간 ").append(start).append('~').append(end)
			.append("\n진척률 ").append(progress).append("%\n단계 ").append(phaseName)
			.append("\n지연 ").append(delayCount).append(" 병목 ").append(bottleneckCount)
			.append(" 인력편중 ").append(overloadCount).append(" 업무일지 ").append(worklogs.size()).append('\n');
		appendTasks(text, "금주완료", done);
		appendTasks(text, "금주진행", inProgress);
		appendTasks(text, "차주", nextWeek);
		text.append("마일스톤 ");
		milestones.stream().limit(PROMPT_ITEMS).forEach(item -> text.append(item.name()).append('(').append(item.date()).append(") "));
		text.append("\n이슈 ");
		issues.stream().limit(PROMPT_ITEMS).forEach(item -> text.append(item.title()).append('[').append(item.severity()).append("] "));
		text.append("\n업무일지 ");
		worklogs.stream().limit(PROMPT_ITEMS).forEach(worklog -> {
			final String content = worklog.getContent() == null ? "" : worklog.getContent();
			text.append(worklog.getLogDate()).append(' ')
				.append(content.length() <= WORKLOG_SNIPPET ? content : content.substring(0, WORKLOG_SNIPPET))
				.append('\n');
		});
		return text.toString();
	}

	private static void appendTasks(final StringBuilder text, final String label, final List<TaskLine> tasks) {
		text.append(label).append(' ');
		tasks.stream().limit(PROMPT_ITEMS).forEach(task -> text.append(task.name()).append('(').append(task.progress()).append("%) "));
		text.append('\n');
	}

	private static boolean inRange(final LocalDate date, final LocalDate start, final LocalDate end) {
		return date != null && !date.isBefore(start) && !date.isAfter(end);
	}

	private static TaskLine line(final WbsTask task) {
		return new TaskLine(task.getId(), task.getName(), task.getProgress(), task.getStatus().name(), task.getEndDate());
	}
}
