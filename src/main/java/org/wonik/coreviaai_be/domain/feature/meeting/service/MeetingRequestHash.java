package org.wonik.coreviaai_be.domain.feature.meeting.service;

import java.util.ArrayList;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.meeting.service.command.SaveMeetingCommand;
import org.wonik.global.idempotency.RequestFingerprint;

/** 회의록 저장 요청 지문. 문자열은 앞뒤 공백을 빼고, 목록은 개수를 앞에 넣어 항목 경계가 섞이지 않게 한다. */
public final class MeetingRequestHash {
	private MeetingRequestHash() {
	}

	public static String of(final SaveMeetingCommand command) {
		final List<Object> fields = new ArrayList<>();
		fields.add(command.title().strip());
		fields.add(command.heldAt().toString());
		fields.add(command.content());
		fields.add(command.attendees().size());
		command.attendees().forEach(a -> {
			fields.add(a.userId() == null ? null : a.userId().toString());
			fields.add(a.externalName() == null ? null : a.externalName().strip());
		});
		fields.add(command.decisions().size());
		command.decisions().forEach(value -> fields.add(value.strip()));
		fields.add(command.actionItems().size());
		command.actionItems().forEach(item -> {
			fields.add(item.content().strip());
			fields.add(item.assigneeUserId() == null ? null : item.assigneeUserId().toString());
			fields.add(item.dueDate() == null ? null : item.dueDate().toString());
		});
		return RequestFingerprint.of(fields.toArray());
	}
}
