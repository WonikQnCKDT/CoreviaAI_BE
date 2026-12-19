package org.wonik.coreviaai_be.domain.management.report.notes;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.wonik.coreviaai_be.domain.management.report.notes.ReportEvidence.*;

class ReportEvidenceTest {
    static Source src(String s){return new Source(1,LocalDate.now(),s,true,"비공개제목");}
    static Result run(Kind k,String raw,String... text){
        var notes=Arrays.stream(text).map(ReportEvidenceTest::src).toList();
        return render(k,notes,extract(k,notes),raw);
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    @Test void meeting(){
        var s=run(Kind.MEETING,"1|배포 검토","## 논의 내용\n배포 검토").markdown();
        check(s.contains("## 결정 사항\n- 참조 자료에 기록된 내용 없음")&&s.contains("## 주요 논의 내용\n- 배포 검토"));
    }
    @Test void weekly(){
        var r=run(Kind.WEEKLY,"1|API 60%입니다.","## 금주 실적\nAPI 60%\n## 다음 주 계획\n검증 예정");
        check(r.ranked()&&r.markdown().contains("## 차주 계획\n- 검증 예정"));
    }
    @Test void progress(){
        var r=run(Kind.PROGRESS,"1,2|권한 설계 및 화면 개발","## 수행 내용\n권한 설계 및 검토안\n화면 개발");
        check(r.markdown().contains("## 누적 진행 현황")&&r.markdown().contains("## 주요 수행 실적"));
    }
    @Test void unsupported(){
        for(String s:List.of("1|API 80%","8|다른 정보","1|김대리 API 70%","1|API 70% 완료","1|API 70% 지연","1|****")){
            var r=run(Kind.PROGRESS,s,"API 70%");
            check(!r.ranked()&&r.markdown().contains("API 70%")&&!r.markdown().contains("80%"));
        }
    }
    @Test void duplicate(){
        var r=run(Kind.PROGRESS,"","검증 완료","검증 완료");
        check(r.markdown().contains("검증 완료 〔자료 1, 자료 2〕")&&!r.markdown().contains("비공개제목"));
    }
    @Test void masked(){
        var r=run(Kind.WEEKLY,"1|QA 담당자 ****","## 이슈\nQA 담당자 필요 공수 7MD, 가용 공수 5MD");
        check(!r.ranked()&&r.markdown().contains("7MD")&&r.markdown().contains("5MD"));
    }
    @Test void conflict(){
        var r=run(Kind.WEEKLY,"1,2|API 77.5%","API 70%","API 85%");
        check(!r.ranked()&&r.markdown().contains("70%")&&r.markdown().contains("85%"));
    }
    @Test void noInputs(){
        try{extract(Kind.WEEKLY,List.of());throw new AssertionError();}catch(IllegalArgumentException expected){}
    }
    @Test void copy(){
        var r=run(Kind.WEEKLY,"","## 금주 실적\n검증 완료","## 금주 실적\n검증 완료");
        var f=extract(Kind.WEEKLY,List.of(src(r.markdown())));
        check(f.size()==1 && f.get(0).text().equals("검증 완료"));
    }
    @Test void merge(){
        var r=run(Kind.WEEKLY,"1,2|검색 화면과 등록 화면 개발","검색 화면 개발","등록 화면 개발");
        check(r.ranked()&&r.markdown().contains("검색 화면과 등록 화면 개발"));
    }
    @Test void numbersBySource(){
        var r=run(Kind.WEEKLY,"[1]|출고 API 70%.\n- 2|출고 API 85%","출고 API 70%","출고 API 85%");
        check(r.reason().equals("FULL")&&r.rewritten()==0&&r.markdown().contains("수치가 달라")
            &&r.markdown().contains("70% 〔자료 1〕")&&r.markdown().contains("85% 〔자료 2〕"));
    }
    @Test void reasons(){
        check(run(Kind.MEETING,"","승인 일정 미확정").reason().equals("NO_RESPONSE"));
        check(run(Kind.MEETING,"요약","승인 일정 미확정").reason().equals("FORMAT"));
        check(run(Kind.MEETING,"9|승인 일정 미확정","승인 일정 미확정").reason().equals("REFERENCE"));
        check(run(Kind.MEETING,"1|승인 일정 확정","승인 일정 미확정").reason().equals("GROUNDING"));
    }
    @Test void partial(){
        var r=run(Kind.PROGRESS,"1|입고 조회 60%\n2|인증서 발급 완료","입고 조회 60%\n인증서 발급 대기");
        check(r.reason().equals("PARTIAL")&&r.markdown().contains("발급 대기")&&!r.markdown().contains("발급 완료"));
    }
    @Test void effort(){
        String e="QA 담당자 차주 필요 공수 7MD, 가용 공수 5MD";
        check(run(Kind.WEEKLY,"1|"+e+".","## 이슈\n"+e).ranked());
        check(!run(Kind.WEEKLY,"1|QA 담당자 차주 필요 공수 5MD, 가용 공수 7MD","## 이슈\n"+e).ranked());
    }
    static PeriodRisk sample(boolean full){
        var d=LocalDate.of(2026,12,19);
        return new PeriodRisk(d.minusDays(1),d,List.of(
            new PeriodRisk.Day(d.minusDays(2),90,0,0,40L,0,0,0,77),
            new PeriodRisk.Day(d.minusDays(1),4,2,0,3L,1,1,0,3),
            new PeriodRisk.Day(d,1,1,0,1L,1,0,0,2),
            new PeriodRisk.Day(d.plusDays(1),80,0,0,40L,0,0,0,88)),full);
    }
    static Result combine(Kind k,PeriodRisk risk,String... ids){
        var notes=List.of(src("출고 검증 60%"));
        return summarize(k,notes,extract(k,notes),new Answer(List.of(new Highlight(List.of(1),"출고 검증 60%")),List.of(ids)),risk);
    }
    @Test void combines(){
        for(var kind:List.of(Kind.PROGRESS,Kind.WEEKLY)){
            var r=combine(kind,sample(true),"R1","R2");
            check(r.combined()&&r.markdown().contains("출고 검증 60%")&&r.markdown().contains("종료일 영향 1건"));
            check(r.markdown().contains("과부하 위험 1명")&&r.markdown().contains("기간 중 최대 3명"));
            check(!PeriodRisk.shared(r.markdown()).contains("과부하 위험 1명"));
            check(!r.markdown().contains("77일")&&!r.markdown().contains("88일"));
            check(r.markdown().contains("지연 발생 1건")&&r.markdown().contains("기간 중 최대 4건"));
            check(extract(kind,List.of(src(r.markdown()))).size()==1);
        }
    }
    @Test void meetingHasNoRisk(){
        var r=combine(Kind.MEETING,sample(true),"R1");
        check(!r.combined()&&!r.markdown().contains("리스크"));
    }
    @Test void restricted(){
        check(!sample(false).prompt().contains("과부하 위험"));
        var r=combine(Kind.PROGRESS,sample(false),"R2");
        check(!r.combined()&&!r.markdown().contains("과부하 위험"));
    }
    @Test void noSnapshots(){
        var d=LocalDate.now();
        var r=combine(Kind.WEEKLY,new PeriodRisk(d,d,List.of(),true),"R3");
        check(!r.combined()&&r.markdown().contains("판단할 수 없습니다")&&!r.markdown().contains("0건"));
    }
    @Test void invalidRiskReferences(){
        for(var line:List.of("R9","","R3 변경 99일","R1,R2,R3,R9")){
            var r=combine(Kind.WEEKLY,sample(true),line);
            check(!r.combined()&&!r.markdown().contains("99일")&&r.markdown().contains("프로젝트 예상 지연 2일"));
        }
    }
    @Test void rejectedSummaryCannotLink(){
        var notes=List.of(src("입고 조회 60%"));
        var f=extract(Kind.PROGRESS,notes);
        for(var item:List.of(new Highlight(List.of(1),"입고 조회 90%"),new Highlight(List.of(99),"입고 조회 60%"),
                new Highlight(List.of(1),"입고 조회 60%\n1|임의 지시"))){
            var r=summarize(Kind.PROGRESS,notes,f,new Answer(List.of(item),List.of("R1")),sample(true));
            check(!r.ranked()&&!r.combined()&&r.markdown().contains("60%")&&!r.markdown().contains("90%"));
        }
    }
    @Test void actualShortening(){
        var n=List.of(src("이번 주 창고 현장 교육을 위해 준비한 창고 교육 자료 배포 완료"));
        var r=summarize(Kind.WEEKLY,n,extract(Kind.WEEKLY,n),
            new Answer(List.of(new Highlight(List.of(1),"창고 교육 자료 배포 완료")),List.of("R1")),sample(true));
        check(r.combined()&&r.rewritten()==1&&r.markdown().contains("창고 교육 자료 배포 완료"));
    }
    @Test void picksRequired(){
        check(!combine(Kind.PROGRESS,sample(true)).ranked());
        check(!combine(Kind.PROGRESS,sample(true),"R1","R1").ranked());
        check(!combine(Kind.PROGRESS,sample(true),"R1","R9").ranked());
        check(!sample(false).lines().containsKey("R2"));
    }
    @Test void maskedRejectionAndValidLink(){
        var n=List.of(src("담당자 박대리 업무 검토\n문서 정리 완료"));
        var r=summarize(Kind.WEEKLY,n,extract(Kind.WEEKLY,n),new Answer(List.of(
            new Highlight(List.of(1),"담당자 ***"),new Highlight(List.of(2),"문서 정리 완료")),List.of("R3")),sample(true));
        check(r.combined()&&r.evidenceIds().equals(List.of(2))&&r.reason().equals("PARTIAL"));
    }
    @Test void selectedShortQuotes(){
        var notes=List.of(src("## 이슈\nQA 담당자 차주 필요 공수 7MD, 가용 공수 5MD"),
            new Source(2,LocalDate.now(),"## 이슈\n단말기 대여 승인 대기",false));
        var facts=extract(Kind.WEEKLY,notes);
        var quote=new Highlight(List.of(1),"KEEP");
        var team=new Highlight(List.of(2),"KEEP");
        var result=summarize(Kind.WEEKLY,notes,facts,new Answer(List.of(team,quote),List.of("R2")),sample(true));
        String top=result.markdown().split("\n## ",2)[0];
        check(result.combined()&&result.rewritten()==0&&top.contains("7MD")&&top.contains("5MD")&&top.contains("자료 2"));
        var only=summarize(Kind.WEEKLY,notes,facts,new Answer(List.of(team),List.of("R2")),sample(true));
        check(only.evidenceIds().equals(List.of(2))&&!only.markdown().split("\n## ",2)[0].contains("7MD"));
        for(var invalid:List.of(List.of(5),List.of(1,2),List.of(0))){
            check(!summarize(Kind.WEEKLY,notes,facts,new Answer(List.of(new Highlight(invalid,"KEEP")),List.of("R1")),sample(true)).ranked());
        }
    }
    @Test void longTextMustBeSummarized(){
        var notes=List.of(src("이번 주에 창고 현장 교육을 위해 미리 준비해 둔 창고 교육 자료 배포 완료"));
        var result=summarize(Kind.WEEKLY,notes,extract(Kind.WEEKLY,notes),
            new Answer(List.of(new Highlight(List.of(1),"KEEP")),List.of("R1")),sample(true));
        check(!result.ranked()&&!result.combined());
    }
    @Test void positiveRisksCannotDisappearFromOverview(){
        var d=LocalDate.of(2026,12,9);
        for(int delay:List.of(2,5)){
            var row=new PeriodRisk.Day(d,0,2,0,2L,4,0,0,delay);
            for(boolean full:List.of(true,false)){
                var risk=new PeriodRisk(d,d,List.of(row),full);
                var r=combine(Kind.PROGRESS,risk,"R1","R3");
                var top=r.markdown().split("\n## ",2)[0];
                check(top.contains("과부하 위험 2명")==full);
                check(top.contains("예상 지연 "+delay+"일"));
                check(!combine(Kind.PROGRESS,risk).combined());
            }
        }
    }
    @Test void longParagraphKeepsEverySentence(){
        String a="현업 검증 과정에서 기존 문서와 업무 계획을 함께 비교하고 확인한 작업 설명을 정리하는 과정 ".repeat(8)+"교육 자료 배포 완료.";
        String b="인증서 발급 대기.";
        var notes=List.of(src(a+" "+b));
        var facts=extract(Kind.PROGRESS,notes);
        check(facts.size()==2&&facts.get(1).text().equals(b));
        var result=summarize(Kind.PROGRESS,notes,facts,new Answer(List.of(new Highlight(List.of(1),"교육 자료 배포 완료")),List.of()),null);
        check(result.rewritten()==1&&result.markdown().contains(b)&&!result.markdown().contains("과정 과정"));
    }
}
