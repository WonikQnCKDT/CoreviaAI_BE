package org.wonik.coreviaai_be.domain.feature.wbs.service.result;

import java.util.List;

/**
 * WBS 변경 결과. 이동·하위작업 변경은 다른 항목의 순서·상위 기간·version도 바꾸므로 바뀐 뒤의 트리 전체를 함께 돌려준다.
 * 멱등 재전송에 저장되므로 JPA 엔티티 대신 값 객체 트리를 담는다.
 *
 * @param taskId 등록·수정·이동·삭제한 항목 ID
 * @param tasks  바뀐 뒤의 WBS 트리 전체(표시 순서대로)
 */
public record WbsTaskChange(Long taskId, List<WbsTaskItem> tasks) {
}
