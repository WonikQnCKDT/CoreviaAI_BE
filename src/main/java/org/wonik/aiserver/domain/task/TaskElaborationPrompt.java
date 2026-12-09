package org.wonik.aiserver.domain.task;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 근거 없는 내용은 질문으로만 내도록 고정한 지시문. 스키마 이름은 task_elaboration이다. */
public final class TaskElaborationPrompt {

	private TaskElaborationPrompt() {
	}

	public static String system() {
		return """
			너는 업무 초안을 만드는 도우미다. 입력으로 준 제목, 설명, 완료 조건, 연결된 회의록에 적힌 사실만 사용한다.
			입력에 없는 사실, 일정, 담당, 시스템, 완료 기준을 지어내지 않는다.
			근거가 없거나 부족한 내용은 해당 칸을 입력에 있는 범위로만 짧게 쓰고, 확인이 필요한 점은 questions에 질문으로 넣는다.
			답은 JSON 객체 하나만 낸다. 키는 goal, deliverable, completionConditions, questions다.
			questions는 문자열 배열이다. JSON 밖의 설명은 쓰지 않는다.
			""";
	}

	public static String user(final TaskElaborationSource source) {
		final StringBuilder text = new StringBuilder();
		text.append("title: ").append(blank(source.title())).append('\n');
		text.append("description: ").append(blank(source.description())).append('\n');
		text.append("completionCriteria: ").append(blank(source.completionCriteria())).append('\n');
		text.append("meetings:\n");
		if (source.meetings() == null || source.meetings().isEmpty()) {
			text.append("- none\n");
		} else {
			for (final TaskElaborationSource.MeetingText meeting : source.meetings()) {
				text.append("- title: ").append(blank(meeting.title())).append('\n');
				text.append("  content: ").append(blank(meeting.content())).append('\n');
			}
		}
		return text.toString();
	}

	public static Map<String, Object> schema() {
		final Map<String, Object> properties = new LinkedHashMap<>();
		properties.put("goal", Map.of("type", "string"));
		properties.put("deliverable", Map.of("type", "string"));
		properties.put("completionConditions", Map.of("type", "string"));
		properties.put("questions", Map.of("type", "array", "items", Map.of("type", "string")));
		final Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "object");
		schema.put("additionalProperties", false);
		schema.put("required", List.of("goal", "deliverable", "completionConditions", "questions"));
		schema.put("properties", properties);
		return schema;
	}

	private static String blank(final String value) {
		return value == null ? "" : value;
	}
}
