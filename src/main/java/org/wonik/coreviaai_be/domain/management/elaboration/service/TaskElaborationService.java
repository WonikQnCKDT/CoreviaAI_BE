package org.wonik.coreviaai_be.domain.management.elaboration.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.aiserver.domain.task.TaskElaborationContent;
import org.wonik.aiserver.domain.task.TaskElaborationGenerator;
import org.wonik.aiserver.domain.task.TaskElaborationSource;
import org.wonik.coreviaai_be.domain.management.elaboration.dto.AcceptTaskElaborationRequest;
import org.wonik.coreviaai_be.domain.management.elaboration.dto.TaskElaborationResponse;
import org.wonik.coreviaai_be.domain.management.elaboration.entity.TaskElaborationDraft;
import org.wonik.coreviaai_be.domain.management.elaboration.repository.TaskElaborationDraftRepository;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.ActionItem;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.Meeting;
import org.wonik.coreviaai_be.domain.feature.meeting.repository.ActionItemRepository;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.service.TaskDetailService;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 업무 구체화(FR-TSK-11). PM은 프로젝트의 모든 업무, 개발자·QA는 본인 담당만.
 * 수락 전에는 업무를 바꾸지 않고, 수락한 칸만 기존 업무 수정 경로로 반영한다.
 */
@Service
@RequiredArgsConstructor
public class TaskElaborationService {

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate actionGate;
	private final WbsTaskRepository taskRepository;
	private final ActionItemRepository actionItemRepository;
	private final TaskElaborationDraftRepository draftRepository;
	private final TaskElaborationGenerator generator;
	private final TaskDetailService taskDetailService;
	private final AuditLogger auditLogger;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	@Transactional
	public TaskElaborationResponse request(final AuditActor actor, final Long projectId, final Long taskId) {
		final WbsTask task = requireEditableTask(actor.userId(), projectId, taskId);
		final TaskElaborationContent content = generator.generate(new TaskElaborationSource(
			task.getName(),
			task.getDescription(),
			task.getCompletionCriteria(),
			meetingTexts(projectId, taskId)
		));
		final TaskElaborationDraft saved = draftRepository.save(TaskElaborationDraft.draft(
			projectId,
			taskId,
			actor.userId(),
			content.goal(),
			content.deliverable(),
			content.completionConditions(),
			jsonMapper.writeValueAsString(content.questions()),
			clock.instant()
		));
		auditLogger.record(
			actor,
			AuditAction.AI_TASK_ELABORATION_REQUESTED,
			AuditTargetType.WBS_TASK,
			taskId,
			AuditChanges.create().value("taskId", taskId)
		);
		return TaskElaborationResponse.from(saved, content.questions());
	}

	@Transactional
	public TaskElaborationResponse accept(
		final AuditActor actor,
		final Long projectId,
		final Long taskId,
		final Long draftId,
		final AcceptTaskElaborationRequest request
	) {
		requireEditableTask(actor.userId(), projectId, taskId);
		final TaskElaborationDraft draft = draft(projectId, taskId, draftId);
		final String description = normalize(request.description());
		final String completionCriteria = normalize(request.completionCriteria());
		final List<String> acceptedFields = new ArrayList<>();
		if (description != null) {
			acceptedFields.add("description");
		}
		if (completionCriteria != null) {
			acceptedFields.add("completionCriteria");
		}
		taskDetailService.applyAcceptedElaboration(actor, projectId, taskId, description, completionCriteria);
		draft.accept(description, completionCriteria);
		auditLogger.record(
			actor,
			AuditAction.AI_TASK_ELABORATION_ACCEPTED,
			AuditTargetType.WBS_TASK,
			taskId,
			AuditChanges.create().value("taskId", taskId).value("acceptedFields", acceptedFields)
		);
		return TaskElaborationResponse.from(draft, readQuestions(draft.getQuestions()));
	}

	@Transactional
	public TaskElaborationResponse reject(
		final AuditActor actor,
		final Long projectId,
		final Long taskId,
		final Long draftId
	) {
		requireEditableTask(actor.userId(), projectId, taskId);
		final TaskElaborationDraft draft = draft(projectId, taskId, draftId);
		draft.reject();
		auditLogger.record(
			actor,
			AuditAction.AI_TASK_ELABORATION_REJECTED,
			AuditTargetType.WBS_TASK,
			taskId,
			AuditChanges.create().value("taskId", taskId).value("acceptedFields", List.of())
		);
		return TaskElaborationResponse.from(draft, readQuestions(draft.getQuestions()));
	}

	private WbsTask requireEditableTask(final Long userId, final Long projectId, final Long taskId) {
		accessPolicy.requireWritable(accessPolicy.getVisibleProject(userId, projectId));
		final List<ProjectActor> actors = actionGate.actorsOf(userId, projectId);
		final boolean pm = actors.contains(ProjectActor.PM);
		final boolean worker = actors.contains(ProjectActor.DEVELOPER) || actors.contains(ProjectActor.QA);
		if (!pm && !worker) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		final WbsTask task = taskRepository.findByIdAndProjectId(taskId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.WBS_TASK_NOT_FOUND));
		if (!pm && !task.isAssignedTo(userId)) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		return task;
	}

	private List<TaskElaborationSource.MeetingText> meetingTexts(final Long projectId, final Long taskId) {
		final Set<Long> seen = new LinkedHashSet<>();
		final List<TaskElaborationSource.MeetingText> meetings = new ArrayList<>();
		for (final ActionItem item : actionItemRepository.findPointingAtTask(projectId, taskId)) {
			final Meeting meeting = item.getMeeting();
			if (meeting == null || !seen.add(meeting.getId())) {
				continue;
			}
			meetings.add(new TaskElaborationSource.MeetingText(meeting.getTitle(), meeting.getContent()));
		}
		return meetings;
	}

	private TaskElaborationDraft draft(final Long projectId, final Long taskId, final Long draftId) {
		return draftRepository.findByIdAndProjectIdAndTaskId(draftId, projectId, taskId)
			.orElseThrow(() -> new CustomException(ErrorCode.TASK_ELABORATION_NOT_FOUND));
	}

	private List<String> readQuestions(final String questions) {
		try {
			final JsonNode node = jsonMapper.readTree(questions);
			if (node == null || !node.isArray()) {
				return List.of();
			}
			final List<String> values = new ArrayList<>();
			for (final JsonNode item : node) {
				values.add(item.asString());
			}
			return values;
		} catch (final JacksonException ex) {
			return List.of();
		}
	}

	private static String normalize(final String value) {
		if (value == null) {
			return null;
		}
		final String stripped = value.strip();
		return stripped.isEmpty() ? null : stripped;
	}
}
