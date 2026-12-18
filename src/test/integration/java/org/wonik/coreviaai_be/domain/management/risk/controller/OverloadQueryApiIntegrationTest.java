package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFeatureAssignment;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.type.DepartmentType;
import org.wonik.coreviaai_be.domain.project.entity.type.Methodology;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectVisibility;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskSnapshotWriter;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcWorker;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.support.ApiIntegrationTestSupport;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/**
 * 프로젝트의 최신 스냅샷을 기준으로 업무 과부하 정보를 조회한다.
 *
 * 일반 사용자는 프로젝트 공개 범위에 따라 담당자별 정보를 조회한다.
 * 경영진은 기존 권한에 따라 부서 단위 집계 정보만 조회한다.
 * 시스템 관리자 및 미인증 사용자의 접근 제한은 유지한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OverloadQueryApiIntegrationTest
        extends ApiIntegrationTestSupport {

    private static final LocalDate BASE =
            LocalDate.of(2026, 11, 9);

    @Autowired
    private RiskSnapshotWriter snapshotWriter;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ProjectFeatureAssignmentRepository
            featureAssignmentRepository;

    @Autowired
    private ProjectMemberRepository memberRepository;

    private Long projectId;

    private User pm;
    private User developer;
    private User outsider;
    private User edge;
    private User qa;

    private Long childDepartmentId;
    private String childDepartmentName;

    @BeforeEach
    void arrange() {

        final var parent =
                saveDepartment("편중상위", null);

        final var child =
                saveDepartment("편중하위", parent.getId());

        final var other =
                saveDepartment("편중외부", null);

        childDepartmentId = child.getId();
        childDepartmentName = child.getName();

        pm = saveUser(
                "ov-pm",
                USER_PASSWORD,
                SystemRole.USER,
                parent.getId());

        developer = saveUser(
                "ov-dev",
                USER_PASSWORD,
                SystemRole.USER,
                child.getId());

        qa = saveUser(
                "ov-qa",
                USER_PASSWORD,
                SystemRole.USER,
                child.getId());

        final User business = saveUser(
                "ov-biz",
                USER_PASSWORD,
                SystemRole.USER,
                child.getId());

        outsider = saveUser(
                "ov-out",
                USER_PASSWORD,
                SystemRole.USER,
                other.getId());

        edge = saveUser(
                "ov-edge",
                USER_PASSWORD,
                SystemRole.USER,
                child.getId());

        final Project project =
                projectRepository.save(Project.create(
                        "OVLD01",
                        "편중 프로젝트",
                        LocalDate.of(2026, 11, 2),
                        LocalDate.of(2026, 12, 31),
                        ProjectVisibility.COMPANY,
                        2L,
                        Methodology.WATERFALL,
                        DepartmentType.SW,
                        pm.getId()));

        projectId = project.getId();

        featureAssignmentRepository.save(
                ProjectFeatureAssignment.of(
                        projectId,
                        ProjectFeature.WBS));

        memberRepository.save(ProjectMember.of(
                projectId,
                pm.getId(),
                ProjectActor.PM));

        memberRepository.save(ProjectMember.of(
                projectId,
                developer.getId(),
                ProjectActor.DEVELOPER));

        memberRepository.save(ProjectMember.of(
                projectId,
                qa.getId(),
                ProjectActor.QA));

        memberRepository.save(ProjectMember.of(
                projectId,
                business.getId(),
                ProjectActor.BUSINESS_OWNER));

        memberRepository.save(ProjectMember.of(
                projectId,
                outsider.getId(),
                ProjectActor.DEVELOPER));

        memberRepository.save(ProjectMember.of(
                projectId,
                edge.getId(),
                ProjectActor.DEVELOPER));

        snapshotWriter.save(
                new RiskResult(
                        projectId,
                        BASE,
                        LocalDate.of(2026, 12, 31),
                        LocalDate.of(2026, 12, 31),
                        0,
                        List.of(),
                        List.of(
                                person(
                                        developer,
                                        "12.10",
                                        "5.00",
                                        "7.10",
                                        "242.00",
                                        OverloadJudge.Judgment.OVERLOAD_RISK),

                                person(
                                        outsider,
                                        "12.10",
                                        "5.00",
                                        "7.10",
                                        "242.00",
                                        OverloadJudge.Judgment.OVERLOAD_RISK),

                                person(
                                        edge,
                                        "12.00",
                                        "5.00",
                                        "7.00",
                                        "240.00",
                                        OverloadJudge.Judgment.OVERLOAD_RISK),

                                person(
                                        qa,
                                        "1.00",
                                        "5.00",
                                        "-4.00",
                                        "20.00",
                                        OverloadJudge.Judgment.NORMAL))),

                RiskRecalcWorker.RULE_VERSION,
                Instant.parse("2026-11-09T00:01:00Z"));
    }

    @Test
    @DisplayName("PM은 과부하 담당자만 보고 정상 담당자는 목록에서 제외한다")
    void pmSeesOverloadedAssigneesFromLatestSnapshot()
            throws Exception {

        final Cookie pmCookie =
                loginOk(pm.getLoginId(), USER_PASSWORD);

        final JsonNode pmView =
                readResponse(
                        getAs(
                                pmCookie,
                                "/api/projects/{projectId}/risk-overloads",
                                projectId));

        assertThat(pmView.get("scope").asString())
                .isEqualTo("ASSIGNEES");

        assertThat(pmView.get("thresholdPercent").asInt())
                .isEqualTo(100);

        assertThat(pmView.get("runDate").asString())
                .isEqualTo("2026-11-09");

        final List<Long> assigneeIds =
                new ArrayList<>();

        pmView.get("assignees").forEach(node -> {

            final Long assigneeId =
                    node.get("userId").asLong();

            assigneeIds.add(assigneeId);

            final String expectedAllocation =
                    edge.getId().equals(assigneeId)
                            ? "240.00"
                            : "242.00";

            assertThat(
                    new BigDecimal(
                            node.get("allocationPercent").asString()))
                    .isEqualByComparingTo(expectedAllocation);

            assertThat(
                    node.get("availableDays").asInt())
                    .isEqualTo(5);
        });

        assertThat(assigneeIds)
                .containsExactlyInAnyOrder(
                        developer.getId(),
                        outsider.getId(),
                        edge.getId());

        assertThat(pmView.get("departments").size())
                .isZero();
    }

    @Test
    @DisplayName("시스템 관리자의 프로젝트 조회 제한을 유지한다")
    void systemAdminIsBlockedByProjectRouteRule()
            throws Exception {

        final User admin =
                saveUser(
                        "ov-admin",
                        USER_PASSWORD,
                        SystemRole.SYSTEM_ADMIN,
                        childDepartmentId);

        final Cookie cookie =
                loginOk(
                        admin.getLoginId(),
                        USER_PASSWORD);

        expectError(
                getAs(
                        cookie,
                        "/api/projects/{projectId}/risk-overloads",
                        projectId),

                ErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("프로젝트 개발자는 담당자별 과부하 정보를 조회할 수 있다")
    void developerCanViewAssignees()
            throws Exception {

        final Cookie devCookie =
                loginOk(
                        developer.getLoginId(),
                        USER_PASSWORD);

        final JsonNode view =
                readResponse(
                        getAs(
                                devCookie,
                                "/api/projects/{projectId}/risk-overloads",
                                projectId));

        assertAssigneeView(view);
    }

    @Test
    @DisplayName("QA 담당자도 담당자별 과부하 정보를 조회할 수 있다")
    void qaCanViewAssignees()
            throws Exception {

        final Cookie cookie =
                loginOk(
                        qa.getLoginId(),
                        USER_PASSWORD);

        final JsonNode view =
                readResponse(
                        getAs(
                                cookie,
                                "/api/projects/{projectId}/risk-overloads",
                                projectId));

        assertAssigneeView(view);
    }

    @Test
    @DisplayName("전사 공개 프로젝트는 일반 사내 사용자도 조회할 수 있다")
    void companyVisibleProjectCanBeReadByNonMember()
            throws Exception {

        final User viewer =
                saveUser(
                        "ov-company-viewer",
                        USER_PASSWORD,
                        SystemRole.USER,
                        childDepartmentId);

        final Cookie cookie =
                loginOk(
                        viewer.getLoginId(),
                        USER_PASSWORD);

        final JsonNode view =
                readResponse(
                        getAs(
                                cookie,
                                "/api/projects/{projectId}/risk-overloads",
                                projectId));

        assertAssigneeView(view);
    }

    @Test
    @DisplayName("경영진에게는 소속 범위의 부서별 집계 정보만 제공한다")
    void executiveSeesDepartmentCountsOnly()
            throws Exception {

        final User executive =
                saveUser(
                        "ov-exec",
                        USER_PASSWORD,
                        SystemRole.EXECUTIVE,
                        childDepartmentId);

        final Cookie cookie =
                loginOk(
                        executive.getLoginId(),
                        USER_PASSWORD);

        final JsonNode view =
                readResponse(
                        getAs(
                                cookie,
                                "/api/projects/{projectId}/risk-overloads",
                                projectId));

        assertThat(view.get("scope").asString())
                .isEqualTo("DEPARTMENTS");

        assertThat(view.get("assignees").size())
                .isZero();

        assertThat(view.get("departments"))
                .hasSize(1);

        assertThat(
                view.get("departments")
                        .get(0)
                        .get("name")
                        .asString())
                .isEqualTo(childDepartmentName);

        assertThat(
                view.get("departments")
                        .get(0)
                        .get("overloadedCount")
                        .asInt())
                .isEqualTo(2);

        assertThat(view.toString())
                .doesNotContain(developer.getName())
                .doesNotContain(outsider.getName());
    }

    @Test
    @DisplayName("현업 담당자는 개인별 과부하 정보를 조회할 수 있다")
    void businessOwnerCanViewAssignees()
            throws Exception {

        final Cookie business =
                loginOk(
                        "ov-biz",
                        USER_PASSWORD);

        final JsonNode view =
                readResponse(
                        getAs(
                                business,
                                "/api/projects/{projectId}/risk-overloads",
                                projectId));

        assertAssigneeView(view);
    }

    @Test
    @DisplayName("로그인하지 않은 사용자는 조회할 수 없다")
    void anonymousIsRejected()
            throws Exception {

        expectError(
                getAs(
                        null,
                        "/api/projects/{projectId}/risk-overloads",
                        projectId),

                ErrorCode.UNAUTHORIZED);
    }

    /**
     * 프로젝트 조회 권한을 가진 일반 사용자가
     * PM과 동일한 담당자별 과부하 결과를 받는지 검증한다.
     */
    private void assertAssigneeView(
            final JsonNode view) {

        assertThat(view.get("scope").asString())
                .isEqualTo("ASSIGNEES");

        final List<Long> assigneeIds =
                new ArrayList<>();

        view.get("assignees").forEach(node ->
                assigneeIds.add(
                        node.get("userId").asLong()));

        assertThat(assigneeIds)
                .containsExactlyInAnyOrder(
                        developer.getId(),
                        outsider.getId(),
                        edge.getId());

        assertThat(view.get("departments").size())
                .isZero();
    }

    private static PersonLoadResult person(
            final User user,
            final String w01,
            final String w02,
            final String w03,
            final String w04,
            final OverloadJudge.Judgment judgment) {

        return new PersonLoadResult(
                user.getId(),
                new BigDecimal(w01),
                new BigDecimal(w02),
                new BigDecimal(w03),
                new BigDecimal(w04),
                judgment);
    }
}