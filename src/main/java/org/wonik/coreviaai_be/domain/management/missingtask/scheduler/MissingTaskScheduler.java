package org.wonik.coreviaai_be.domain.management.missingtask.scheduler;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.management.missingtask.service.MissingTaskRefreshService;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 매일 프로젝트별 누락 의심을 다시 계산한다. 스케줄은 이미 켜져 있는 애플리케이션 스케줄러를 쓴다. */
@Component
@ConditionalOnProperty(name = "app.missing-task.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class MissingTaskScheduler {

	private final ProjectRepository projectRepository;
	private final MissingTaskRefreshService refreshService;

	@Scheduled(cron = "${app.missing-task.cron:0 40 0 * * *}", zone = "Asia/Seoul")
	public void refreshDaily() {
		for (final Long projectId : projectRepository.findAllIds()) {
			try {
				refreshService.refresh(projectId);
			} catch (final RuntimeException ex) {
				log.error("Scheduled missing-task refresh failed. projectId={}", projectId, ex);
			}
		}
	}
}
