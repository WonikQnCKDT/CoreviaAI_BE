package org.wonik.coreviaai_be.domain.feature.issue.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.issue.dto.request.SaveIssueRequest;
import org.wonik.coreviaai_be.domain.feature.issue.dto.request.TransitionIssueRequest;
import org.wonik.coreviaai_be.domain.feature.issue.dto.response.IssueHistoryResponse;
import org.wonik.coreviaai_be.domain.feature.issue.dto.response.IssueResponse;
import org.wonik.coreviaai_be.domain.feature.issue.entity.Issue;
import org.wonik.coreviaai_be.domain.feature.issue.entity.IssueStatusHistory;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueStatus;
import org.wonik.coreviaai_be.domain.feature.issue.policy.IssueContent;
import org.wonik.coreviaai_be.domain.feature.issue.policy.IssueWorkflow;
import org.wonik.coreviaai_be.domain.feature.issue.repository.IssueRepository;
import org.wonik.coreviaai_be.domain.feature.issue.repository.IssueStatusHistoryRepository;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubRegistrationService;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteFolder;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteFolderRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.ProjectPhase;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectPermissionScope;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.entity.UserStatus;
import org.wonik.global.user.repository.UserRepository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

/** 이슈 등록·조회·워크플로(FR-ISS-01·02). 상태 이력은 추가만 한다. */
@Service
@RequiredArgsConstructor
public class IssueService {

	private static final String INBOX_NAME = "수신함";

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectActionGate actionGate;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final ProjectMemberRepository memberRepository;
	private final ProjectPhaseRepository phaseRepository;
	private final WbsTaskRepository taskRepository;
	private final UserRepository userRepository;
	private final IssueRepository issueRepository;
	private final IssueStatusHistoryRepository historyRepository;
	private final NoteFolderRepository folderRepository;
	private final NoteRepository noteRepository;
	private final KnowledgeHubRegistrationService knowledgeHubRegistrationService;
	private final Clock clock;
	private final EntityManager entityManager;

	@Transactional
	public IssueResponse create(final Long userId, final Long projectId, final SaveIssueRequest request) {
		requireFeature(userId, projectId);
		final ProjectPermissionScope scope = actionGate.require(userId, projectId, ProjectAction.ISSUE_EDIT);
		if (scope == ProjectPermissionScope.NONE) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		final Prepared prepared = prepare(projectId, request);
		final Issue issue = issueRepository.save(Issue.register(
			projectId, request.issueType(), request.severity(), prepared.title(), prepared.description(),
			prepared.steps(), prepared.environment(), prepared.assigneeUserId(), userId, request.dueDate(),
			prepared.relatedTaskId(), prepared.phaseId()));
		historyRepository.save(IssueStatusHistory.of(issue.getId(), null, IssueStatus.REGISTERED, null, userId, clock.instant()));
		entityManager.flush();
		return toResponse(issue, null);
	}

	@Transactional(readOnly = true)
	public IssueResponse find(final Long userId, final Long projectId, final Long issueId) {
		requireFeature(userId, projectId);
		return toResponse(issue(projectId, issueId), null);
	}

	@Transactional(readOnly = true)
	public CursorPage<IssueResponse> findPage(
		final Long userId,
		final Long projectId,
		final IssueStatus status,
		final CursorPageRequest page
	) {
		requireFeature(userId, projectId);
		final List<Issue> fetched = issueRepository.findPage(projectId, status, page.cursorId(), page.fetchPageable());
		final CursorPage<Issue> issues = CursorPage.of(fetched, page.size(), Issue::getId);
		final Map<Long, String> taskNames = namesOfTasks(issues.items());
		final Map<Long, String> phaseNames = namesOfPhases(issues.items());
		return issues.map(issue -> IssueResponse.of(
			issue,
			taskNames.get(issue.getRelatedTaskId()),
			phaseNames.get(issue.getPhaseId()),
			null));
	}

	@Transactional
	public IssueResponse update(final Long userId, final Long projectId, final Long issueId, final SaveIssueRequest request) {
		requireFeature(userId, projectId);
		final Issue issue = issue(projectId, issueId);
		final ProjectPermissionScope scope = actionGate.require(userId, projectId, ProjectAction.ISSUE_EDIT);
		if (scope == ProjectPermissionScope.OWN && !issue.isOwnedBy(userId)) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		requireVersion(issue, request.version());
		final Prepared prepared = prepare(projectId, request);
		issue.changeDetails(request.issueType(), request.severity(), prepared.title(), prepared.description(),
			prepared.steps(), prepared.environment(), prepared.assigneeUserId(), request.dueDate(),
			prepared.relatedTaskId(), prepared.phaseId());
		entityManager.flush();
		return toResponse(issue, null);
	}

	@Transactional
	public IssueResponse transition(final Long userId, final Long projectId, final Long issueId, final TransitionIssueRequest request) {
		requireFeature(userId, projectId);
		final Issue issue = issue(projectId, issueId);
		final ProjectPermissionScope scope = actionGate.require(userId, projectId, ProjectAction.ISSUE_WORKFLOW);
		if (scope == ProjectPermissionScope.OWN && !issue.isAssignedTo(userId)) {
			throw new CustomException(ErrorCode.PROJECT_ACTION_FORBIDDEN);
		}
		requireVersion(issue, request.version());
		final boolean saveToKnowledge = Boolean.TRUE.equals(request.saveToKnowledgeHub());
		if (saveToKnowledge && request.status() != IssueStatus.CLOSED) {
			throw new CustomException(ErrorCode.INVALID_ISSUE);
		}
		IssueWorkflow.requireTransition(issue.getStatus(), request.status());
		if (IssueWorkflow.isDefectClose(issue.getIssueType(), issue.getStatus(), request.status())
			&& !actionGate.actorsOf(userId, projectId).contains(ProjectActor.QA)) {
			throw new CustomException(ErrorCode.ISSUE_DEFECT_CLOSE_QA_ONLY);
		}
		final IssueStatus from = issue.getStatus();
		issue.moveTo(request.status(), clock.instant());
		historyRepository.save(IssueStatusHistory.of(
			issue.getId(), from, request.status(), IssueContent.comment(request.comment()), userId, clock.instant()));
		Long noteId = null;
		if (saveToKnowledge) {
			noteId = saveKnowledgeNote(userId, projectId, issue);
		}
		entityManager.flush();
		return toResponse(issue, noteId);
	}

	@Transactional(readOnly = true)
	public CursorPage<IssueHistoryResponse> findHistories(
		final Long userId,
		final Long projectId,
		final Long issueId,
		final CursorPageRequest page
	) {
		requireFeature(userId, projectId);
		issue(projectId, issueId);
		final List<IssueStatusHistory> fetched = historyRepository.findPage(issueId, page.cursorId(), page.fetchPageable());
		return CursorPage.of(fetched, page.size(), IssueStatusHistory::getId).map(IssueHistoryResponse::from);
	}

	private Long saveKnowledgeNote(final Long userId, final Long projectId, final Issue issue) {
		final NoteFolder inbox = folderRepository.findFirstByUserIdAndProjectIdIsNullAndDefaultFolderTrue(userId)
			.orElseGet(() -> folderRepository.save(NoteFolder.of(userId, null, INBOX_NAME, 0, true)));
		final String content = "원본: /projects/" + projectId + "/issues/" + issue.getId()
			+ "\n\n" + nullToEmpty(issue.getDescription())
			+ "\n\n" + nullToEmpty(issue.getReproduceSteps());
		final Note note = noteRepository.save(Note.of(userId, inbox.getId(), issue.getTitle(), content.strip()));
		knowledgeHubRegistrationService.request(userId, note.getId());
		return note.getId();
	}

	private Prepared prepare(final Long projectId, final SaveIssueRequest request) {
		if (request.issueType() == null || request.severity() == null) {
			throw new CustomException(ErrorCode.INVALID_ISSUE);
		}
		final Long assignee = request.assigneeUserId();
		if (assignee != null) {
			requireActiveMember(projectId, assignee);
		}
		final Long taskId = request.relatedTaskId();
		if (taskId != null && taskRepository.findByIdAndProjectId(taskId, projectId).isEmpty()) {
			throw new CustomException(ErrorCode.WBS_TASK_NOT_FOUND);
		}
		final Long phaseId = request.phaseId();
		if (phaseId != null && phaseRepository.findByIdAndProjectId(phaseId, projectId).isEmpty()) {
			throw new CustomException(ErrorCode.PROJECT_PHASE_NOT_FOUND);
		}
		return new Prepared(
			IssueContent.title(request.title()),
			IssueContent.optional(request.description(), IssueContent.TEXT_MAX),
			IssueContent.defectSteps(request.issueType(), request.reproduceSteps()),
			IssueContent.defectEnvironment(request.issueType(), request.environment()),
			assignee,
			taskId,
			phaseId
		);
	}

	private void requireActiveMember(final Long projectId, final Long userId) {
		final User user = userRepository.findById(userId).orElse(null);
		final Set<Long> members = new HashSet<>();
		for (final ProjectMember member : memberRepository.findAllByProjectIdAndUserIdIn(projectId, List.of(userId))) {
			members.add(member.getUserId());
		}
		if (user == null || user.getStatus() != UserStatus.ACTIVE || !members.contains(userId)) {
			throw new CustomException(ErrorCode.INVALID_ISSUE_ASSIGNEE);
		}
	}

	private void requireFeature(final Long userId, final Long projectId) {
		accessPolicy.getVisibleProject(userId, projectId);
		if (!featureRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.ISSUE)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
	}

	private Issue issue(final Long projectId, final Long issueId) {
		return issueRepository.findByIdAndProjectId(issueId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.ISSUE_NOT_FOUND));
	}

	private static void requireVersion(final Issue issue, final Long version) {
		if (version == null || issue.getVersion() != version) {
			throw new CustomException(ErrorCode.CONCURRENT_MODIFICATION);
		}
	}

	private Map<Long, String> namesOfTasks(final List<Issue> issues) {
		final Set<Long> ids = new HashSet<>();
		for (final Issue issue : issues) {
			if (issue.getRelatedTaskId() != null) {
				ids.add(issue.getRelatedTaskId());
			}
		}
		final Map<Long, String> names = new HashMap<>();
		if (!ids.isEmpty()) {
			for (final WbsTask task : taskRepository.findAllById(ids)) {
				names.put(task.getId(), task.getName());
			}
		}
		return names;
	}

	private Map<Long, String> namesOfPhases(final List<Issue> issues) {
		final Set<Long> ids = new HashSet<>();
		for (final Issue issue : issues) {
			if (issue.getPhaseId() != null) {
				ids.add(issue.getPhaseId());
			}
		}
		final Map<Long, String> names = new HashMap<>();
		if (!ids.isEmpty()) {
			for (final ProjectPhase phase : phaseRepository.findAllById(ids)) {
				names.put(phase.getId(), phase.getName());
			}
		}
		return names;
	}

	private IssueResponse toResponse(final Issue issue, final Long knowledgeNoteId) {
		final String taskName = issue.getRelatedTaskId() == null ? null
			: taskRepository.findById(issue.getRelatedTaskId()).map(WbsTask::getName).orElse(null);
		final String phaseName = issue.getPhaseId() == null ? null
			: phaseRepository.findById(issue.getPhaseId()).map(ProjectPhase::getName).orElse(null);
		return IssueResponse.of(issue, taskName, phaseName, knowledgeNoteId);
	}

	private static String nullToEmpty(final String value) {
		return value == null ? "" : value;
	}

	private record Prepared(
		String title,
		String description,
		String steps,
		String environment,
		Long assigneeUserId,
		Long relatedTaskId,
		Long phaseId
	) {
	}
}
