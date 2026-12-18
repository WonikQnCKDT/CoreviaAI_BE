package org.wonik.coreviaai_be.domain.project.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import org.wonik.coreviaai_be.domain.project.service.command.ActionPermissionChangeCommand;
import org.wonik.coreviaai_be.domain.project.service.command.CreateProjectCommand;
import org.wonik.coreviaai_be.domain.project.service.command.InitialMember;
import org.wonik.global.idempotency.RequestFingerprint;

/**
 * 프로젝트 생성 요청 지문. 레코드의 toString에 기대지 않고 필드를 명시적으로 넣는다.
 * 집합(부서·액터·기능·멤버 액터)은 정렬해서 넣는다. HashSet의 순회 순서는 실행마다 달라질 수 있어서,
 * 그대로 넣으면 서버 재시작 뒤 같은 재전송이 REQUEST_ID_CONFLICT가 된다. 순서가 의미 있는 목록(단계, 권한 변경)은 그대로 넣는다.
 */
public final class ProjectCreateFingerprint {

	private ProjectCreateFingerprint() {
	}

	public static String of(final CreateProjectCommand command) {
		final List<Object> fields = new ArrayList<>();
		fields.add(command.name() == null ? null : command.name().strip());
		fields.add(command.code());
		fields.add(command.startDate());
		fields.add(command.endDate());
		addSorted(fields, command.departmentIds());
		fields.add(command.visibility());
		fields.add(command.templateId());
		fields.add(command.methodology());
		addOrdered(fields, command.phases());
		fields.add(command.departmentType());
		addSorted(fields, command.actors());
		addSorted(fields, command.features());
		addMembers(fields, command.members());
		fields.add(command.gateApproverActor());
		addPermissions(fields, command.permissions());
		return RequestFingerprint.of(fields.toArray());
	}

	private static <T extends Comparable<? super T>> void addSorted(final List<Object> fields,
		final Collection<T> values) {
		if (values == null) {
			fields.add(null);
			return;
		}
		fields.add(values.size());
		values.stream().sorted().forEach(fields::add);
	}

	private static void addOrdered(final List<Object> fields, final List<?> values) {
		if (values == null) {
			fields.add(null);
			return;
		}
		fields.add(values.size());
		fields.addAll(values);
	}

	private static void addMembers(final List<Object> fields, final List<InitialMember> members) {
		if (members == null) {
			fields.add(null);
			return;
		}
		fields.add(members.size());
		members.stream()
			.sorted(Comparator.comparing(InitialMember::userId, Comparator.nullsFirst(Comparator.naturalOrder())))
			.forEach(member -> {
				fields.add(member.userId());
				addSorted(fields, member.actors());
			});
	}

	private static void addPermissions(final List<Object> fields, final List<ActionPermissionChangeCommand> changes) {
		if (changes == null) {
			fields.add(null);
			return;
		}
		fields.add(changes.size());
		for (final ActionPermissionChangeCommand change : changes) {
			fields.add(change.actor());
			fields.add(change.action());
			fields.add(change.scope());
		}
	}
}
