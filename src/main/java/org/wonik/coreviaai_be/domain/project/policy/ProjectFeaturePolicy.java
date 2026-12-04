package org.wonik.coreviaai_be.domain.project.policy;

import java.util.Set;

import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 프로젝트 생성·설정·템플릿에 공통으로 적용하는 기능 조합 규칙. */
public final class ProjectFeaturePolicy {
    private ProjectFeaturePolicy() {
    }

    public static void validate(final Set<ProjectFeature> features, final boolean hasPhases) {
        for (final ProjectFeature feature : features) {
            if (!feature.selectableFor(hasPhases)) {
                throw new CustomException(ErrorCode.FEATURE_NOT_AVAILABLE);
            }
        }
        if (features.contains(ProjectFeature.KANBAN) && !features.contains(ProjectFeature.WBS)) {
            throw new CustomException(ErrorCode.WBS_FEATURE_REQUIRED);
        }
    }
}
