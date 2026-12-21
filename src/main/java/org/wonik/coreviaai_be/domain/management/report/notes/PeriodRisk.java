package org.wonik.coreviaai_be.domain.management.report.notes;

import java.time.LocalDate;
import java.util.*;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

/** Daily snapshots describe states, not additive incidents. */
record PeriodRisk(LocalDate start, LocalDate end, List<Day> days, boolean full, Long latestSnapshotId) {
    PeriodRisk(LocalDate start,LocalDate end,List<Day> days,boolean full){this(start,end,days,full,null);}
    record Day(LocalDate date,long delayed,long atRisk,long behind,Long overload,
               long project,long milestone,long successor,int slip) {}
    PeriodRisk {
        if(start.isAfter(end))throw new IllegalArgumentException("period");
        days=days.stream().filter(d->!d.date().isBefore(start)&&!d.date().isAfter(end))
            .sorted(Comparator.comparing(Day::date)).toList();
    }
    static final String LOAD="업무 과부하";
    boolean available(){return !days.isEmpty();}
    String period(){return start+" ~ "+end;}
    private String metric(String label,ToLongFunction<Day> fn,String unit){
        var last=days.get(days.size()-1);
        long value=fn.applyAsLong(last);
        Day peak=days.stream().max(Comparator.comparingLong(fn)).orElseThrow();
        long max=fn.applyAsLong(peak);
        return label+" "+value+unit+(max>value?" (기간 중 최대 "+max+unit+" · "+peak.date()+")":"");
    }
    Map<String,String> lines(){
        Map<String,String> m=new LinkedHashMap<>();
        if(!available())return m;
        m.put("R1","일정 지연 · "+metric("지연 발생",Day::delayed,"건")+", "+
            metric("지연 위험",Day::atRisk,"건")+", "+metric("진행 부진",Day::behind,"건"));
        if(full&&days.get(days.size()-1).overload()!=null)
            m.put("R2",LOAD+" · "+metric("과부하 위험",d->Objects.requireNonNullElse(d.overload(),0L),"명"));
        m.put("R3","일정 영향도 · "+metric("종료일 영향",Day::project,"건")+", "+
            metric("마일스톤 영향",Day::milestone,"건")+", "+metric("후행 업무 영향",Day::successor,"건")+
            ", "+metric("프로젝트 예상 지연",Day::slip,"일"));
        return m;
    }
    static String headline(String line){
        int split=line.indexOf(" · ");
        String[] details=line.substring(split+3).split(", ");
        // Keep the period peak even if the latest value has returned to zero.
        var relevant=Arrays.stream(details).filter(v->!v.matches(".* 0(건|명|일)$")).toList();
        return line.substring(0,split+3)+(relevant.isEmpty()?(line.startsWith(LOAD)?"과부하 위험 0명":"마지막 분석에서 해당 항목 0건"):String.join(", ",relevant));
    }
    Set<String> active(){
        Set<String> result=new LinkedHashSet<>();
        for(var day:days){
            if(day.delayed()>0||day.atRisk()>0||day.behind()>0)result.add("R1");
            if(full&&day.overload()!=null&&day.overload()>0)result.add("R2");
            if(day.project()>0||day.milestone()>0||day.successor()>0||day.slip()>0)result.add("R3");
        }
        result.retainAll(lines().keySet());
        return result;
    }
    String context(){
        if(!available())return "분석 기준일 "+period()+" · 저장된 자동 분석 결과 없음";
        return "분석 기준일 "+period()+" · 분석 기록 "+days.size()+"일 · 마지막 분석 "+days.get(days.size()-1).date();
    }
    String prompt(){
        return "\n[서버 제공 AI 리스크 분석 결과] "+context()+"\n"+
            lines().entrySet().stream().map(e->e.getKey()+" "+e.getValue()).collect(Collectors.joining("\n"));
    }
    String detail(){
        StringBuilder b=new StringBuilder("## AI 리스크 분석 결과\n").append(context()).append("\n");
        if(available()){
            var last=days.get(days.size()-1);
            b.append("\n마지막 공식 분석에서 지연 발생 업무 ").append(last.delayed())
                .append("건, 지연 위험 업무 ").append(last.atRisk()).append("건, 진행 부진 업무 ")
                .append(last.behind()).append("건이 확인됐습니다. 프로젝트 예상 종료 지연은 ")
                .append(last.slip()).append("영업일입니다.\n\n");
            lines().values().forEach(s->b.append("- ").append(s).append("\n"));
            if(!lines().containsKey("R2"))b.append("- 업무 과부하 · ").append(full?"분석 자료 없음":"상세 조회 권한 필요").append("\n");
        }else b.append("- 해당 기간의 위험 여부를 판단할 수 없습니다.\n");
        return b.append("\n").toString();
    }
    static String shared(String body){
        return body.replaceAll("(?m)^- (?:리스크 요약 · )?업무 과부하 · [^\\r\\n]*","- 업무 과부하 · 상세 조회 권한 필요");
    }
}
