package org.wonik.coreviaai_be.domain.note.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.note.entity.Note;
import org.wonik.coreviaai_be.domain.note.entity.type.NoteShareType;
import org.wonik.coreviaai_be.domain.note.repository.NoteShareRepository;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * 노트 접근 판정(FR-PSN-05, NFR-05). 기본 거부: 소유자이거나, 유효한 공유가 있고 활성 사용자일 때만 읽을 수 있다.
 * 쓰기·내보내기·링크·공유 관리는 소유자만 가능하며, 이 정책은 읽기만 판정한다.
 * 판정은 요청마다 다시 하므로 공유 해제와 프로젝트 멤버 제외가 즉시 반영된다.
 */
@Component
@RequiredArgsConstructor
public class NoteAccessPolicy {

	private final NoteShareRepository shareRepository;
	private final UserRepository userRepository;

	/** 회사 노트는 개인 노트 API로 소유하거나 읽지 않는다. 지식 허브 API로만 다룬다. */
	public boolean isOwner(final Note note, final Long userId) {
		return note.isPersonal() && note.getUserId().equals(userId);
	}

	/** 소유자이거나, 공유를 통해 읽을 수 있고 본인이 활성 사용자일 때 true. */
	@Transactional(readOnly = true)
	public boolean canRead(final Note note, final Long userId) {
		if (!note.isPersonal()) {
			return false;
		}
		if (isOwner(note, userId)) {
			return true;
		}
		if (!isActiveUser(userId)) {
			return false;
		}
		return shareRepository.countReadableShares(note.getId(), userId, NoteShareType.USER, NoteShareType.PROJECT) > 0;
	}

	/** 공유받은 사람이 읽을 수 있고 소유자는 아닌 경우. 응답에서 readOnly 표시에 쓴다. */
	public boolean isReadOnlyFor(final Note note, final Long userId) {
		return !isOwner(note, userId);
	}

	public boolean isActiveUser(final Long userId) {
		return userRepository.findById(userId).map(User::isActive).orElse(false);
	}
}
