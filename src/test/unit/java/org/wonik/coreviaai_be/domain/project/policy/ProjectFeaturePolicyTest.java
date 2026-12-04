package org.wonik.coreviaai_be.domain.project.policy;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class ProjectFeaturePolicyTest {
    @Test
    void kanbanRequiresWbsRegardlessOfPhases() {
        for (boolean phases : new boolean[] {false, true}) {
            assertThatThrownBy(() -> ProjectFeaturePolicy.validate(Set.of(ProjectFeature.KANBAN), phases))
                .isInstanceOfSatisfying(CustomException.class,
                    error -> org.assertj.core.api.Assertions.assertThat(error.getErrorCode()).isEqualTo(ErrorCode.WBS_FEATURE_REQUIRED));
        }
    }

    @Test
    void wbsAloneBothAndNeitherAreAllowed() {
        assertThatCode(() -> ProjectFeaturePolicy.validate(Set.of(), false)).doesNotThrowAnyException();
        assertThatCode(() -> ProjectFeaturePolicy.validate(Set.of(ProjectFeature.WBS), false)).doesNotThrowAnyException();
        assertThatCode(() -> ProjectFeaturePolicy.validate(Set.of(ProjectFeature.WBS, ProjectFeature.KANBAN), false)).doesNotThrowAnyException();
    }

    @Test
    void disabledAndPhaseDependentFeaturesRemainRejected() {
        assertThatThrownBy(() -> ProjectFeaturePolicy.validate(Set.of(ProjectFeature.GIT), true))
            .isInstanceOfSatisfying(CustomException.class,
                error -> org.assertj.core.api.Assertions.assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FEATURE_NOT_AVAILABLE));
        assertThatThrownBy(() -> ProjectFeaturePolicy.validate(Set.of(ProjectFeature.DELIVERABLE), false))
            .isInstanceOfSatisfying(CustomException.class,
                error -> org.assertj.core.api.Assertions.assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FEATURE_NOT_AVAILABLE));
    }
}
