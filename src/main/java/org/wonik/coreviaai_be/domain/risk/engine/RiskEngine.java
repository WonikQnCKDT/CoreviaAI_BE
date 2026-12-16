package org.wonik.coreviaai_be.domain.risk.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.wonik.coreviaai_be.domain.risk.engine.calc.DelayIndicators;
import org.wonik.coreviaai_be.domain.risk.engine.calc.DelayValues;
import org.wonik.coreviaai_be.domain.risk.engine.calc.ImpactIndicators;
import org.wonik.coreviaai_be.domain.risk.engine.calc.OverloadIndicators;
import org.wonik.coreviaai_be.domain.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.risk.engine.judge.DelayJudge;
import org.wonik.coreviaai_be.domain.risk.engine.judge.ImpactJudge;
import org.wonik.coreviaai_be.domain.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.risk.engine.result.RiskScoreBasis;
import org.wonik.coreviaai_be.domain.risk.engine.result.TaskRiskResult;

/**
 * 지표 계산 진입점. 입력과 기준일만으로 결과를 만든다.
 * DB, 시계, 스프링 빈에 의존하지 않으므로 같은 입력이면 항상 같은 결과가 나온다.
 */
public final class RiskEngine {

    private RiskEngine() {
    }

    public static RiskResult compute(final RiskInput input) {
        Map<Long, DelayValues> delays = new LinkedHashMap<>();
        for (TaskInput task : input.projectTasks()) {
            delays.put(task.id(), DelayIndicators.compute(task, input.baseDate(), input.projectTasks()));
        }

        ImpactIndicators.Summary impact = ImpactIndicators.compute(input, delays);

        List<TaskRiskResult> taskResults = new ArrayList<>(input.projectTasks().size());
        for (TaskInput task : input.projectTasks()) {
            DelayValues delay = delays.get(task.id());
            var delayJudgment = DelayJudge.judge(delay, task.completed(), task.progressPercent());
            var impactValues = impact.byTask().get(task.id());
            var impactStatus = ImpactJudge.judge(impactValues);
            var impactCause = ImpactJudge.cause(impactValues);
            taskResults.add(new TaskRiskResult(task.id(), delay, delayJudgment, impactValues, impactStatus,
                    impactCause));
        }

        // 과부하는 담당자가 맡은 모든 프로젝트를 합산한다. 이 프로젝트의 업무를 맡은 담당자만 계산한다.
        TreeSet<Long> assignees = new TreeSet<>();
        for (TaskInput task : input.projectTasks()) {
			assignees.addAll(task.assigneeIds());
        }
        List<PersonLoadResult> persons = new ArrayList<>(assignees.size());
        for (Long personId : assignees) {
            OverloadIndicators.PersonLoad load =
                    OverloadIndicators.compute(personId, input.baseDate(), input.personTasks());
            persons.add(new PersonLoadResult(personId, load.w01(), load.w02(), load.w03(), load.w04(),
                    OverloadJudge.judge(load.w03())));
        }

        return new RiskResult(
                input.projectId(),
                input.baseDate(),
                input.projectPlannedEnd(),
                impact.projectExpectedEnd(),
                impact.projectDelayDays(),
                taskResults,
                persons,
                RiskScoreBasis.calculate(input, impact, taskResults, persons));
    }
}
