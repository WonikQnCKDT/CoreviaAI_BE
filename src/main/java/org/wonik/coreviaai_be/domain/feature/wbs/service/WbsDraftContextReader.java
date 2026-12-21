package org.wonik.coreviaai_be.domain.feature.wbs.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.ProjectPhase;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectPhaseRepository;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.feature.wbs.policy.WbsDraftAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.DraftExistingTask;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.DraftNote;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.DraftProjectPhase;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.DraftTeamMember;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.GenerateWbsDraftCommand;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.WbsDraftContext;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubCompanyNoteService;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * AI 초안 생성 입력을 한 번의 읽기 트랜잭션으로 모은다. AI 호출(최대 수십 초)을 트랜잭션 밖에서 하기 위해
 * 생성 서비스에서 분리했다(be-principles: 긴 트랜잭션 안에서 외부 호출 금지).
 * <p>
 * 프로젝트 기간은 선택 입력이라(FR-PRJ-01) 비어 있을 수 있고, 그대로 aiserver에 넘긴다.
 * 근거 자료는 첨부 노트, 지식 허브 공개 문서, 전사 공용 문서이며 모두 요청자 권한으로만 읽는다.
 */
@Component
@RequiredArgsConstructor
public class WbsDraftContextReader {

	/** 노트·지식 허브·전사 공용 문서 본문을 초안 입력에 담는 최대 글자 수. 넘으면 잘라서 truncated로 표시한다. */
	private static final int MAX_NOTE_CHARS = 4_000;

	private final WbsDraftAccessPolicy draftAccessPolicy;
	private final ProjectPhaseRepository phaseRepository;
	private final ProjectMemberRepository memberRepository;
	private final UserRepository userRepository;
	private final WbsTaskRepository taskRepository;
	private final NoteService noteService;
	private final KnowledgeHubBrowseService knowledgeBrowseService;
	private final KnowledgeHubCompanyNoteService companyNoteService;

	@Transactional(readOnly = true)
	public WbsDraftContext read(final Long userId, final Long projectId, final GenerateWbsDraftCommand command) {
		final Project project = draftAccessPolicy.getDraftableProject(userId, projectId);

		final List<DraftExistingTask> existingTasks =
			taskRepository.findAllByProjectIdAndParentTaskIdIsNullOrderBySortOrderAscIdAsc(projectId).stream()
				.map(task -> new DraftExistingTask(task.getId(), task.getPhaseId(), task.getName(), task.getStatus()))
				.toList();

		final List<ProjectMember> members = memberRepository.findAllByProjectIdOrderById(projectId);
		final Map<Long, String> names = userRepository.findAllById(members.stream().map(ProjectMember::getUserId).toList())
			.stream()
			.collect(Collectors.toMap(User::getId, User::getName));
		final List<DraftTeamMember> teamMembers = members.stream()
			.map(member -> new DraftTeamMember(member.getUserId(), names.get(member.getUserId()), member.getActor()))
			.toList();

		return new WbsDraftContext(
			project.getId(),
			project.getName(),
			project.getStartDate(),
			project.getEndDate(),
			phaseRepository.findAllByProjectIdOrderByPhaseOrder(projectId).stream()
				.map(phase -> new DraftProjectPhase(phase.getId(), phase.getName(), phase.getPhaseOrder()))
				.toList(),
			existingTasks,
			teamMembers,
			readSources(userId, command),
			command
		);
	}

	/** 첨부 노트를 먼저, 지식 허브 공개 문서와 전사 공용 문서를 그 뒤에 순서대로 담는다. */
	private List<DraftNote> readSources(final Long userId, final GenerateWbsDraftCommand command) {
		final List<DraftNote> notes = readNotes(userId, command.noteIds());
		final List<DraftNote> knowledge = readKnowledge(userId, command.knowledgeIds(), command.noteIds());
		final List<DraftNote> company = readCompany(command.companyNoteIds());
		return Stream.of(notes, knowledge, company)
			.flatMap(List::stream)
			.toList();
	}

	/** 노트는 요청자 권한으로 읽는다. 열람할 수 없는 노트는 존재를 숨기려고 NOTE_NOT_FOUND가 난다. */
	private List<DraftNote> readNotes(final Long userId, final List<Long> noteIds) {
		return noteIds.stream()
			.map(noteId -> toDraftNote(noteService.getNote(userId, noteId).note()))
			.toList();
	}

	/**
	 * 지식 허브 공개 문서는 승인된 버전의 제목·본문을 읽는다. 공개 중이 아니거나 요청자가 볼 수 없으면
	 * KNOWLEDGE_REGISTRATION_NOT_FOUND가 난다. 이미 노트로 첨부한 원본 노트와 같은 문서는 한 번만 담는다.
	 */
	private List<DraftNote> readKnowledge(final Long userId, final List<Long> knowledgeIds,
		final List<Long> attachedNoteIds) {
		return knowledgeIds.stream()
			.map(registrationId -> knowledgeBrowseService.getPublished(userId, registrationId))
			.filter(entry -> !attachedNoteIds.contains(entry.noteId()))
			.map(WbsDraftContextReader::toDraftNote)
			.toList();
	}

	/**
	 * 전사 공용 문서(관리자가 쓴 회사 노트)는 로그인한 사용자 모두 읽을 수 있다. 없는 번호이거나 개인 노트면
	 * KNOWLEDGE_COMPANY_NOTE_NOT_FOUND가 난다.
	 */
	private List<DraftNote> readCompany(final List<Long> companyNoteIds) {
		return companyNoteIds.stream()
			.map(companyNoteService::get)
			.map(WbsDraftContextReader::toDraftNote)
			.toList();
	}

	static DraftNote toDraftNote(final Note note) {
		return limit(note.getId(), note.getTitle(), note.getContent());
	}

	static DraftNote toDraftNote(final KnowledgeHubEntryView entry) {
		return limit(entry.noteId(), entry.title(), entry.content());
	}

	private static DraftNote limit(final Long id, final String title, final String rawContent) {
		final String content = rawContent == null ? "" : rawContent;
		final boolean truncated = content.length() > MAX_NOTE_CHARS;
		return new DraftNote(id, title, truncated ? content.substring(0, MAX_NOTE_CHARS) : content, truncated);
	}
}
