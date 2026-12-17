package org.wonik.coreviaai_be.domain.management.risk.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.DelayValues;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.DependencyInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.MilestoneInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactCause;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.TaskRiskResult;

/**
 * PDF 01 "00 공통 프로젝트 예시" 값으로 엔진을 검증한다.
 * 기준일 2026-12-09(업무 종료 시점), 계획 종료 2026-12-18.
 */
class RiskEnginePdfExampleTest {

    private static final LocalDate BASE = LocalDate.of(2026, 12, 9);
    private static final LocalDate PLANNED_END = LocalDate.of(2026, 12, 18);

    private static final long A = 1, B = 2, C = 3, D = 4, E = 5, F = 6, G = 7;
    private static final long DEV1 = 101, DEV2 = 102, DEV3 = 103, DEV4 = 104;

    private static RiskResult compute() {
        List<TaskInput> tasks = List.of(
                task(A, DEV1, "2026-12-07", "2026-12-11", "5", 20, false),
                task(B, DEV2, "2026-12-14", "2026-12-15", "2", 0, false),
                task(C, DEV2, "2026-12-17", "2026-12-17", "1", 0, false),
                task(D, DEV2, "2026-12-18", "2026-12-18", "1", 0, false),
                task(E, DEV1, "2026-12-14", "2026-12-18", "3", 0, false),
                task(F, DEV3, "2026-12-07", "2026-12-08", "2", 50, false),
                task(G, DEV4, "2026-12-07", "2026-12-16", "4", 25, false));
        RiskInput input = new RiskInput(
                1L,
                PLANNED_END,
                BASE,
                tasks,
                tasks,
                List.of(new DependencyInput(A, B), new DependencyInput(B, C), new DependencyInput(C, D)),
                List.of(
                        new MilestoneInput(1L, LocalDate.of(2026, 12, 17), Set.of(C)),
                        new MilestoneInput(2L, LocalDate.of(2026, 12, 18), Set.of(D))));
        return RiskEngine.compute(input);
    }

    @Test
    void 업무A_지연_지표가_PDF와_같다() {
        TaskRiskResult a = find(compute(), A);
        DelayValues d = a.delay();

        assertThat(d.d01()).isEqualTo(5);
        assertThat(d.d02()).isEqualTo(3);
        assertThat(d.d03()).isEqualTo(2);
        assertThat(d.d04()).isEqualByComparingTo("60");
        assertThat(d.d05()).isEqualByComparingTo("-40");
        assertThat(d.d07()).isEqualByComparingTo("4");
        assertThat(d.d08()).isEqualByComparingTo("2");
        assertThat(d.d09()).isEqualByComparingTo("2");
        assertThat(a.delayJudgment()).isEqualTo(DelayJudgment.DELAY_RISK);
    }

    @Test
    void 업무G_진행부진_지표가_PDF와_같다() {
        TaskRiskResult g = find(compute(), G);
        assertThat(g.delay().d04()).isEqualByComparingTo("37.5");
        assertThat(g.delay().d05()).isEqualByComparingTo("-12.5");
        assertThat(g.delay().d09()).isEqualByComparingTo("-2");
        assertThat(g.delayJudgment()).isEqualTo(DelayJudgment.PROGRESS_BEHIND);
    }

    @Test
    void 업무F_가용공수0이면_부하율을_비우고_마감경과로_지연발생() {
        TaskRiskResult f = find(compute(), F);
        assertThat(f.delay().d05()).isEqualByComparingTo("-50");
        assertThat(f.delay().d09()).isEqualByComparingTo("1");
        assertThat(f.delay().zeroCapacity()).isTrue();
        assertThat(f.delay().d10()).isNull();
        assertThat(f.delay().d11()).isEqualTo(1);
        assertThat(f.delayJudgment()).isEqualTo(DelayJudgment.DELAY_OCCURRED);
    }

    @Test
    void 개발자1_과부하는_여러_업무의_W07을_합산한다() {
        PersonLoadResult dev1 = findPerson(compute(), DEV1);
        assertThat(dev1.w01()).isEqualByComparingTo("5.8");
        assertThat(dev1.w02()).isEqualByComparingTo("5");
        assertThat(dev1.w03()).isEqualByComparingTo("0.8");
        assertThat(dev1.w04()).isEqualByComparingTo("116");
        assertThat(dev1.judgment()).isEqualTo(OverloadJudge.Judgment.OVERLOAD_RISK);
    }

    @Test
    void 개발자2는_분석기간_부하가_가용량_이하라_정상이다() {
        PersonLoadResult dev2 = findPerson(compute(), DEV2);
        assertThat(dev2.w03().signum()).isNegative();
        assertThat(dev2.judgment()).isEqualTo(OverloadJudge.Judgment.NORMAL);
    }

    @Test
    void 업무A_파급효과와_프로젝트_예상_종료일이_PDF와_같다() {
        RiskResult result = compute();
        TaskRiskResult a = find(result, A);

        assertThat(a.impact().i02()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(a.impact().i03()).isEqualTo(2);
        assertThat(result.projectExpectedEnd()).isEqualTo(LocalDate.of(2026, 12, 21));
        assertThat(result.projectDelayDays()).isEqualTo(1);
    }

    @Test
    void 업무별_영향_범위와_원인이_PDF_8쪽_표와_같다() {
        RiskResult result = compute();

        // 업무, I02 완료, I03 지연, I05 유입, I14 자체, I06 후행, I07 마일스톤, I12 경로, 영향 범위, 원인
        assertImpact(result, A, "2026-12-15", 2, 0, 2, 3, 2, 1, ImpactStatus.PROJECT_END, ImpactCause.SELF_DELAY);
        assertImpact(result, B, "2026-12-17", 2, 2, 0, 2, 2, 1, ImpactStatus.PROJECT_END, ImpactCause.PREDECESSOR_DELAY);
        assertImpact(result, C, "2026-12-18", 1, 1, 0, 1, 2, 1, ImpactStatus.PROJECT_END, ImpactCause.PREDECESSOR_DELAY);
        assertImpact(result, D, "2026-12-21", 1, 1, 0, 0, 1, 1, ImpactStatus.PROJECT_END, ImpactCause.PREDECESSOR_DELAY);
        assertImpact(result, E, "2026-12-18", 0, 0, 0, 0, 0, 0, ImpactStatus.NONE, ImpactCause.NO_DELAY);
        assertImpact(result, F, "2026-12-10", 2, 0, 2, 0, 0, 0, ImpactStatus.NONE, ImpactCause.SELF_DELAY);
        assertImpact(result, G, "2026-12-14", 0, 0, 0, 0, 0, 0, ImpactStatus.NONE, ImpactCause.NO_DELAY);
    }

    @Test
    void 선후행_여유와_전달_지연_I04_I05가_PDF와_같다() {
        RiskResult result = compute();
        // A→B: 여유 0, 전달 2 / B→C: 여유 1, 전달 1 / C→D: 여유 0, 전달 1
        assertThat(find(result, B).impact().i05Inbound()).isEqualTo(2);
        assertThat(find(result, C).impact().i05Inbound()).isEqualTo(1);
        assertThat(find(result, D).impact().i05Inbound()).isEqualTo(1);
    }

    @Test
    void 엔진은_같은_입력이면_같은_결과를_낸다() {
        assertThat(compute()).isEqualTo(compute());
    }

    private static TaskRiskResult find(final RiskResult result, final long taskId) {
        return result.tasks().stream()
                .filter(t -> t.taskId() == taskId)
                .findFirst()
                .orElseThrow();
    }

    private static PersonLoadResult findPerson(final RiskResult result, final long personId) {
        return result.persons().stream()
                .filter(p -> p.personId() == personId)
                .findFirst()
                .orElseThrow();
    }

    private static void assertImpact(final RiskResult result, final long taskId, final String finish,
                                     final int i03, final int i05Inbound, final int i14, final int i06,
                                     final int i07, final int i12, final ImpactStatus status,
                                     final ImpactCause cause) {
        TaskRiskResult t = find(result, taskId);
        assertThat(t.impact().i02()).isEqualTo(LocalDate.parse(finish));
        assertThat(t.impact().i03()).isEqualTo(i03);
        assertThat(t.impact().i05Inbound()).isEqualTo(i05Inbound);
        assertThat(t.impact().i14()).isEqualTo(i14);
        assertThat(t.impact().i06()).isEqualTo(i06);
        assertThat(t.impact().i07()).isEqualTo(i07);
        assertThat(t.impact().i12()).isEqualTo(i12);
        assertThat(t.impactStatus()).isEqualTo(status);
        assertThat(t.impactCause()).isEqualTo(cause);
    }

    private static TaskInput task(final long id, final long assignee, final String start, final String end,
                                  final String md, final int progress, final boolean completed) {
        return new TaskInput(id, 1L, assignee, LocalDate.parse(start), LocalDate.parse(end),
                new BigDecimal(md), progress, completed);
    }
}
