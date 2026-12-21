package org.wonik.coreviaai_be.domain.management.report.notes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.wonik.coreviaai_be.domain.management.risk.report.RiskReportData;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.*;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationPriority;

/** Markdown projection of trusted report data; no LLM or risk calculation. */
final class ReportRiskMarkdown {
    static final int LIMIT=ReportRiskAppendix.LIMIT;
    private static final int TABLE_BUDGET=2000;
    private ReportRiskMarkdown(){}
    static String unpack(String value){return ReportRiskAppendix.unpack(value);}
    static String render(RiskReportData d,LocalDate start,LocalDate end){
        return render(d,start,end,"");
    }
    static String render(RiskReportData d,LocalDate start,LocalDate end,String conclusion){
        StringBuilder b=new StringBuilder();
        b.append("### ").append(d.manualAnalysis()?"저장된 수동 분석 상세":"마지막 공식 자동 분석 상세").append("\n\n")
            .append("분석 기준일: ").append(d.score().baseDate()).append(" · 스냅샷: ").append(d.snapshotId()).append("\n\n")
            .append(d.manualAnalysis()?"수치와 판정은 저장된 수동 분석 기준입니다.\n\n":"자동 분석의 업무명과 담당자명은 현재 WBS의 표시 정보이며, 수치와 판정은 저장된 스냅샷 기준입니다.\n\n")
            .append("공수 예측 기간: ").append(value(d.analysisStartDate())).append(" ~ ").append(value(d.analysisEndDate())).append("\n\n")
            .append("프로젝트 위험 점수: ").append(score(d.score().riskScore())).append(" / 계획 종료일: ")
            .append(value(d.projectPlannedEnd())).append(" / 예상 종료일: ").append(value(d.projectExpectedEnd()))
            .append(" / 예상 종료 지연: ").append(d.projectDelayDays()).append("영업일\n\n");
        table(b,"위험 점수 추이 (기존 보고서 이력 최대 12개)",List.of("분석 기준일","위험 점수","공수 예측 시작","공수 예측 종료","승인 계획","산정 규칙"),
            d.history().stream().filter(h->!h.item().baseDate().isBefore(start)&&!h.item().baseDate().isAfter(end))
                .map(h->List.of(value(h.item().baseDate()),score(h.item().riskScore()),value(h.analysisStartDate()),value(h.analysisEndDate()),value(h.item().planVersion()),value(h.item().ruleVersion()))).toList());
        table(b,"일정 지연 감지 — 업무별 저장 근거",List.of("업무","담당자","계획 진척률","실제 진척률","진척 차이","잔여 필요 공수","잔여 가용 공수","부족 공수","마감 경과","판정"),
            d.tasks().stream().map(t->{var r=t.result();return List.of(value(t.taskName()),String.join(", ",t.assigneeNames()),unit(r.d04(),"%"),unit(r.d04()==null||r.d05()==null?null:r.d04().add(r.d05()),"%"),unit(r.d05(),"%p"),
                unit(r.d07(),"MD"),unit(r.d08(),"MD"),unit(r.d09(),"MD"),r.d11()+"일",delay(r.delayJudgment()));}).toList());
        table(b,"업무 과부하 감지 — 참여 프로젝트 합산 공수",List.of("담당자","필요 공수","가용 공수","초과/여유 공수(W03)","부하율","판정"),
            d.persons().stream().map(t->{var r=t.result();return List.of(value(t.personName()),unit(r.w01(),"MD"),unit(r.w02(),"MD"),unit(r.w03(),"MD"),unit(r.w04(),"%"),r.judgment()==OverloadJudge.Judgment.OVERLOAD_RISK?"과부하 위험":"정상");}).toList());
        table(b,"일정 영향도 분석 — 업무별 저장 근거",List.of("업무","예상 완료일","예상 지연","선행 영향","자체 추가 지연","후행","마일스톤","종료 초과","영향 범위","원인 추정"),
            d.tasks().stream().map(t->{var r=t.result();return List.of(value(t.taskName()),value(r.i02()),r.i03()+"일",r.i05()+"일",r.i14()+"일",r.i06()+"건",r.i07()+"건",r.i12()+"일",impact(r.impactStatus()),cause(r.impactCause()));}).toList());
        var taskNames=new HashMap<Long,String>();
        d.tasks().forEach(t->taskNames.put(t.taskId(),t.taskName()));
        var personNames=new HashMap<Long,String>();
        d.persons().forEach(t->personNames.put(t.result().personId(),t.personName()));
        var tasks=d.tasks().stream().map(RiskReportData.TaskRow::result).toList();
        var persons=d.persons().stream().map(RiskReportData.PersonRow::result).toList();
        List<List<String>> priorities=new ArrayList<>();
        RiskMitigationPriority.delay(tasks).stream().limit(3).forEach(t->priorities.add(List.of("일정 지연",value(taskNames.get(t.taskId())),delay(t.delayJudgment()))));
        RiskMitigationPriority.overload(persons).stream().limit(3).forEach(t->priorities.add(List.of("업무 과부하",value(personNames.get(t.personId())),"과부하 위험")));
        RiskMitigationPriority.impact(tasks).stream().limit(3).forEach(t->priorities.add(List.of("일정 영향도",value(taskNames.get(t.taskId())),impact(t.impactStatus()))));
        table(b,"유형별 대응 우선순위 (유형별 상위 3개)",List.of("유형","대상","판정"),priorities);
        var rec=d.recommendations();
        if(rec!=null){
            b.append("### 검증된 대응 방안 및 예상 개선 효과\n\n")
                .append("평가 후보 ").append(rec.evaluatedCount()).append("건 / 채택된 대안 ").append(rec.recommendations().size()).append("건입니다. 실제 변경은 적용되지 않았습니다.\n\n");
            if(rec.searchLimited())b.append("후보 탐색 한도에 도달했습니다.\n\n");
            table(b,"대응 우선순위",List.of("순위","대안","위험 점수 전","위험 점수 후","종료 지연 전","종료 지연 후","예상 종료일"),
                rec.recommendations().stream().map(x->{var a=x.assessment();return List.of(value(x.priority()),value(a.candidate().title()),score(a.displayBeforeScore()),score(a.displayAfterScore()),a.beforeDelayDays()+"일",a.afterDelayDays()+"일",value(a.afterExpectedEnd()));}).toList());
            var options=new HashMap<String,String>();
            rec.recommendations().forEach(x->options.put(x.assessment().candidate().candidateId(),"대안 "+x.priority()));
            var names=new HashMap<Long,String>();
            d.tasks().forEach(t->names.put(t.taskId(),t.taskName()));
            var people=new HashMap<Long,String>();
            d.persons().forEach(t->people.put(t.result().personId(),t.personName()));
            table(b,"대응 방안 적용 조건",List.of("순위","업무","변경 유형","담당자","공수","시작일","종료일"),
                rec.recommendations().stream().flatMap(x->x.assessment().candidate().changes().stream().map(c->List.of(value(x.priority()),value(names.getOrDefault(c.taskId(),c.taskName())),changeLabel(c.type()==null?null:c.type().name()),
                    c.assigneeIds()==null?"—":String.join(", ",c.assigneeIds().stream().sorted().map(id->value(people.get(id))).toList()),
                    unit(c.estimatedMd(),"MD"),value(c.startDate()),value(c.endDate())))).toList());
            table(b,"복합 대응 방안",List.of("구성 대안 번호","점수 전","점수 후","예상 종료"),
                rec.decisionSupport().combinationSearch().options().stream().map(c->List.of(
                    String.join(", ",c.candidateIds().stream().map(id->options.getOrDefault(id,"대안 확인 필요")).toList()),value(c.beforeScore()),value(c.afterScore()),value(c.expectedEnd()))).toList());
            table(b,"추가 검토 대상",List.of("업무"),rec.decisionSupport().reviewTasks().stream().map(t->List.of(value(names.get(t.taskId())))).toList());
            table(b,"선후행 관계와 영향",List.of("선행 업무","후행 업무","후행 전체 선행 영향","후행 자체 추가"),
                rec.decisionSupport().dependencyLinks().stream().map(t->List.of(value(names.get(t.predecessorId())),value(names.get(t.successorId())),t.successorInboundDelayWorkdays()+"일",t.successorOwnAdditionalDelayWorkdays()+"일")).toList());
            table(b,"대안 적용 전후 판정 변화",List.of("대안","지연 발생","지연 위험","진행 부진","과부하","마일스톤","후행 업무"),
                rec.decisionSupport().taskGroups().stream().flatMap(g->g.alternatives().stream())
                    .map(a->List.of(options.getOrDefault(a.candidateId(),"대안 확인 필요"),a.before().delayedCount()+" → "+a.after().delayedCount(),
                        a.before().delayRiskCount()+" → "+a.after().delayRiskCount(),a.before().progressBehindCount()+" → "+a.after().progressBehindCount(),
                        a.before().overloadedCount()+" → "+a.after().overloadedCount(),value(a.before().affectedMilestones())+" → "+value(a.after().affectedMilestones()),
                        value(a.before().affectedSuccessors())+" → "+value(a.after().affectedSuccessors()))).toList());
            table(b,"대안 적용 전후 인력 부담",List.of("대안","담당자","부하율 전","부하율 후","초과 공수 전","초과 공수 후"),
                rec.decisionSupport().taskGroups().stream().flatMap(g->g.alternatives().stream())
                    .flatMap(a->a.affectedPeople().stream().map(t->List.of(options.getOrDefault(a.candidateId(),"대안 확인 필요"),value(people.get(t.userId())),
                        unit(t.beforeLoad()==null?null:t.beforeLoad().loadPct(),"%"),unit(t.afterLoad()==null?null:t.afterLoad().loadPct(),"%"),
                        unit(t.beforeLoad()==null?null:t.beforeLoad().excessMd(),"MD"),unit(t.afterLoad()==null?null:t.afterLoad().excessMd(),"MD")))).toList());
        }
        if(d.manualAnalysis()){
            table(b,"저장된 시나리오 비교",List.of("시나리오","위험 점수 전","위험 점수 후","감소 점수"),
                d.scenarios().stream().map(x->List.of(value(x.name()),score(x.simulation().before().riskScore()),score(x.simulation().after().riskScore()),score(x.simulation().displayRiskReduction()))).toList());
            if(conclusion==null||conclusion.isBlank())b.append("### AI 분석 의견 및 PM 후속 조치\n\n저장된 결론이 없습니다. 원본 PDF를 확인해 주세요.\n\n");
            else {
                // Preserve complete conclusion even when very large detail
                // tables would exceed the encrypted sidecar size budget.
                if(b.length()+conclusion.length()>LIMIT)b=new StringBuilder("상세 표는 원본 PDF에서 확인해 주세요. 저장된 결론은 아래에 제공합니다.\n\n");
                b.append(conclusion);
            }
        }
        return b.toString();
    }
    private static void table(StringBuilder b,String title,List<String> headers,List<List<String>> rows){
        b.append("### ").append(title).append("\n\n");
        if(rows.isEmpty()){b.append("해당 저장 자료가 없습니다.\n\n");return;}
        b.append(row(headers)).append(row(Collections.nCopies(headers.size(),"---")));
        int chars=0,n=0;
        for(var cells:rows){
            String line=row(cells);
            if(chars+line.length()>TABLE_BUDGET||b.length()+line.length()>LIMIT-3000)break;
            b.append(line);chars+=line.length();n++;
        }
        if(n<rows.size())b.append("\n전체 ").append(rows.size()).append("건 중 ").append(n).append("건을 표시했습니다. 나머지는 원본 분석에서 확인해 주세요.\n");
        b.append('\n');
    }
    private static String row(List<String> c){
        return "| "+String.join(" | ",c.stream().map(x->ReportEvidence.plain(value(x)).replace("|","｜")).toList())+" |\n";
    }
    private static String value(Object x){return x==null?"—":x instanceof BigDecimal n?n.stripTrailingZeros().toPlainString():x.toString();}
    private static String unit(Object x,String u){return x==null?"미산정":value(x)+u;}
    private static String score(Integer x){return x==null?"미산정":x+"점";}
    private static String changeLabel(String type){
        if(type==null)return "미기재";
        return switch(type){
            case "SUPPORT"->"지원 인력 투입";
            case "ASSIGNEES"->"담당자 재배정";
            case "EFFORT","ESTIMATED_MD"->"예상 공수 변경";
            case "SCHEDULE","DATES","TASK_DATES"->"업무 일정 변경";
            case "PROGRESS"->"진척률 변경 가정";
            case "ADD_TASK"->"업무 추가";
            default->type;
        };
    }
    private static String delay(DelayJudgment x){return x==null?"미산정":switch(x){case COMPLETED->"완료";case DELAY_OCCURRED->"지연 발생";case DELAY_RISK->"지연 위험";case PROGRESS_BEHIND->"진행 부진";case NORMAL->"정상";};}
    private static String impact(ImpactStatus x){return x==null?"미산정":switch(x){case PROJECT_END->"종료일 영향";case MILESTONE->"마일스톤 영향";case SUCCESSOR->"후행 영향";case NONE->"없음";};}
    private static String cause(ImpactCause x){return x==null?"미산정":switch(x){case SELF_DELAY->"자체 추가 지연 추정";case PREDECESSOR_DELAY->"선행 영향 추정";case NO_DELAY->"지연 없음";};}
}
