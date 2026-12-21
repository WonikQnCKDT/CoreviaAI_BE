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
        check(!r.ranked()&&r.markdown().contains("검색 화면 개발")&&r.markdown().contains("등록 화면 개발")&&!r.markdown().contains("검색 화면과 등록 화면 개발"));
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
        check(only.evidenceIds().equals(List.of(2))&&only.markdown().split("\n## ",2)[0].contains("7MD"));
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
        String a="현업 검증 과정에서 기존 문서와 업무 자료를 함께 비교하고 확인한 작업 설명을 정리하는 과정 ".repeat(8)+"교육 자료 배포 완료.";
        String b="인증서 발급 대기.";
        var notes=List.of(src(a+" "+b));
        var facts=extract(Kind.PROGRESS,notes);
        check(facts.size()==2&&facts.get(1).text().equals(b));
        var result=summarize(Kind.PROGRESS,notes,facts,new Answer(List.of(new Highlight(List.of(1),"교육 자료 배포 완료")),List.of()),null);
        check(result.rewritten()==1&&result.markdown().contains(b)&&!result.markdown().contains("과정 과정"));
    }
    @Test void noReorderedFactsOrLostQualifiers(){
        for(String[] pair:List.of(
            new String[]{"서버 개발 완료 화면 검증 대기","화면 개발 완료 서버 검증 대기"},
            new String[]{"시범 창고만 적용하기 위해 미리 준비한 교육 자료 배포 완료","교육 자료 배포 완료"},
            new String[]{"팀장 승인 이후 배포를 위해 미리 준비한 교육 자료 배포 완료","교육 자료 배포 완료"},
            new String[]{"장비 3대 배포 완료","장비 배포 완료"},
            new String[]{"검증 결과 정상으로 확인한 일부 기능 배포 완료","기능 배포 완료"})){
            var result=run(Kind.PROGRESS,"1|"+pair[1],pair[0]);
            check(!result.ranked()&&result.markdown().contains(pair[0]));
        }
    }
    @Test void maskedKeepOnly(){
        var n=List.of(src("내부 업무 담당자 김대리의 인증서 발급 확인을 위한 자료 준비 완료"));
        var f=extract(Kind.WEEKLY,n);
        var guess=summarize(Kind.WEEKLY,n,f,new Answer(List.of(new Highlight(List.of(1),f.get(0).text())),List.of()),null,Set.of(1));
        check(!guess.ranked());
        var keep=summarize(Kind.WEEKLY,n,f,new Answer(List.of(new Highlight(List.of(1),"KEEP")),List.of()),null,Set.of(1));
        check(keep.ranked()&&keep.rewritten()==0);
        String prompt=prompt(f,x->"***",Set.of(1));
        check(prompt.contains("KEEP 전용")&&!prompt.contains("김대리"));
    }
    @Test void politeExtractAndLayout(){
        var d=LocalDate.now();
        var n=List.of(src("이번 주 창고 현장 교육을 위해 준비한 창고 교육 자료 배포 완료"),
            new Source(2,d,"## 차주 계획\n검증 예정",false,"프로젝트 노트"));
        var f=extract(Kind.WEEKLY,n);
        var result=summarize(Kind.WEEKLY,n,f,new Answer(List.of(new Highlight(List.of(1),"창고 교육 자료 배포 완료했습니다.")),List.of("R3")),sample(true));
        check(result.ranked()&&result.rewritten()==1);
        var report=ReportTemplateLayout.format(Kind.WEEKLY,n,result.markdown(),"공정 추적","작성자",d,d,d);
        check(report.contains("창고 교육 자료 배포를 완료했습니다.")&&report.contains("검증 예정입니다.")&&report.contains("자료 2"));
        check(report.contains("프로젝트 예상 지연 2일")&&report.contains("창고 교육 자료 배포"));
        check(!PeriodRisk.shared(report).contains("과부하 위험 1명"));
    }
    @Test void politeSummaryDoesNotInventFacts(){
        check(ReportTemplateLayout.prose("백업 복구 절차 테스트 33건 수행 〔자료 3〕")
            .equals("백업 복구 절차 테스트 33건을 수행했습니다. 〔자료 3〕"));
        check(ReportTemplateLayout.prose("서비스 전환 순서 일정 미확정").contains("미확정 상태입니다."));
        check(!ReportTemplateLayout.prose("검증 완료 여부 확인").contains("완료했습니다"));
        check(!ReportTemplateLayout.prose("배포 승인 대기").contains("승인했습니다"));
        check(ReportTemplateLayout.prose("이번 실무 회의에서 현장 작업자에게 전달하기 위해 미리 준비한 공정 이력 조회 안내서 배포 완료")
            .equals("공정 이력 조회 안내서 배포를 완료했습니다."));
        check(ReportTemplateLayout.prose("이번 실무 회의에서 현장 작업자에게 전달하기 위해 미리 준비한 일부 기능 배포 완료").contains("일부"));
    }
    @Test void paragraphSummaryKeepsVerifiedProgressAndReferences(){
        var day=LocalDate.now();
        var notes=List.of(src("## 금주 실적\n검수 집계 30%\n출고 테스트 12건 수행\n## 이슈\n장비 오류 2건"),new Source(2,day,"## 차주 계획\n검증 예정",false,"공유 노트"));
        var facts=extract(Kind.WEEKLY,notes);
        var result=summarize(Kind.WEEKLY,notes,facts,new Answer(List.of(new Highlight(List.of(1),"KEEP")),List.of()),null);
        String md=ReportTemplateLayout.format(Kind.WEEKLY,notes,result.markdown(),"검증","작성자",day,day,day);
        check(md.contains("검수 집계 진척률은 30%입니다.")&&md.contains("출고 테스트 12건을 수행했습니다."));
        check(!ReportTemplateLayout.prose("불량률 30%").contains("진척률"));
        check(ReportTemplateLayout.prose("현장 단말기 3대 연결 확인").contains("확인 내용이 기록되어 있습니다."));
        check(md.contains("〔자료 1〕"));
    }
    @Test void annexRemainsBeforeReferencesAndCanBeRemoved(){
        String base="## AI 리스크 분석 결과\n요약\n\n## 참조 자료\n- 자료 1";
        String rendered=ReportRiskAppendix.attach(base,ReportRiskAppendix.pack("### 비공개\n123"));
        check(rendered.indexOf(ReportRiskAppendix.HEADING)<rendered.indexOf("## 참조 자료"));
        check(ReportRiskAppendix.without(rendered).equals(base));
        check(!ReportRiskAppendix.without(rendered).contains("123"));
    }
    @Test void annexEchoIsSeparated(){
        String packed=ReportRiskAppendix.pack("### 대상\n권한 제한 인력 정보");
        check(ReportRiskAppendix.stored(packed));
        String rendered=ReportRiskAppendix.attach("공개본문",packed);
        check(rendered.contains("권한 제한 인력 정보")&&ReportRiskAppendix.without(rendered).equals("공개본문"));
        check(ReportRiskAppendix.unpack("기존 서버 지표").isBlank());
    }
    @Test void keepsStoredConclusionIntactWhenDetailMustBeReduced(){
        String conclusion=ReportRiskAppendix.CONCLUSION+"\n\n**PM 후속 조치**\n\n가용 공수를 확인해 주세요.";
        String md="### 상세 표\n\n값\n\n"+conclusion+"\n";
        check(ReportRiskAppendix.conclusionOnly(md).equals(conclusion));
        check(ReportRiskAppendix.conclusionOnly("기존 요약만 있음").isEmpty());
        check(ReportRiskAppendix.conclusionOnly(conclusion).equals(conclusion));
    }
    @Test void readabilityGroupsLargeReportsWithoutLosingFacts(){
        String header="## 누적 실적\n\n| 업무 | 진척률 | 상태 | 비고 |\n| --- | --- | --- | --- |\n";
        String body=header+"| 출고 API 〔자료 1〕 | 70% | — | — |\n| 출고 API 〔자료 2〕 | 85% | — | — |\n"
            +"| 재고 이동 확인 〔자료 3〕 | — | — | — |\n| 데이터 연동 확인 〔자료 4〕 | — | — | — |\n"
            +"| 권한 검증 〔자료 5〕 | — | 완료 | — |\n| 교육 자료 배포 〔자료 6〕 | — | 완료 | — |\n"
            +"| 운영 점검 〔자료 7〕 | — | — | — |\n| 일정 검토 〔자료 8〕 | — | — | — |\n\n"
            +"## AI 리스크 분석 결과\n리스크 수치 5영업일\n\n## 참조 자료\n- 자료 1";
        String md=ReportReadability.organize(body);
        check(md.contains("### 1.")&&md.contains("- 재고 이동 확인 〔자료 3〕"));
        check(md.contains("| 출고 API | 70% 〔자료 1〕 / 85% 〔자료 2〕 | 수치가 달라 확인 필요 |"));
        for(int i=1;i<=8;i++)check(md.contains("〔자료 "+i+"〕"));
        check(md.substring(md.indexOf("## AI 리스크 분석 결과")).equals(body.substring(body.indexOf("## AI 리스크 분석 결과"))));
        check(ReportReadability.organize(md).equals(md));
        var facts=extract(Kind.PROGRESS,List.of(src(md)));
        check(facts.stream().allMatch(f->f.section().equals("주요 수행 실적")));
        check(facts.stream().anyMatch(f->f.text().contains("출고 API")&&f.text().contains("70%")));
        String html=ReportHtml.render("검증",md,"PROGRESS_REPORT");
        check(html.contains("class=\"normal recorded\"")&&html.contains("70%")&&html.contains("85%"));
        check(html.contains("<h3>1.")&&html.contains("<li>재고 이동 확인"));
        check(!ReportHtml.render("<script>x</script>","- <img src=x>","MEETING").contains("<img"));
    }
    @Test void readabilityGroupsMeetingWithoutConvertingDiscussionToDecision(){
        String base="## 논의 내용\n\n"+String.join("\n",List.of("- 권한 확인","- 데이터 연동 검토","- 운영 전환 보류","- 승인 일정 미확정","- 재고 이동 확인","- 출고 승인 검토","- 검증 결과 공유","- 교육 자료 배포 완료"))+"\n\n## 결정 사항\n\n미기재\n\n## 참조 자료\n- 자료 1";
        String md=ReportReadability.organize(base);
        check(md.contains("### 1.")&&md.contains("- 운영 전환 보류")&&md.contains("## 결정 사항\n\n미기재"));
        check(extract(Kind.MEETING,List.of(src(md))).stream().allMatch(f->f.section().equals("주요 논의 내용")));
    }
    @Test void synthesisMergesSharedPredicatesAndKeepsIndividualEvidence(){
        var values=List.of("입고 안내서 배포 완료 〔자료 1〕","출고 안내서 배포 완료 〔자료 2〕",
            "입고 안내서 배포 완료 〔자료 3〕","재고 안내서 배포 예정 〔자료 4〕",
            "출고 안내서 배포 완료 여부 확인 〔자료 5〕");
        var result=ReportSynthesis.compose(values);
        check(result.size()==3);
        check(result.get(0).contains("안내서 배포 완료:")&&result.get(0).contains("입고 〔자료 1, 자료 3〕")
            &&result.get(0).contains("출고 〔자료 2〕"));
        check(result.get(1).equals(values.get(3))&&result.get(2).equals(values.get(4)));
    }
    @Test void synthesisCondensesKnownProseWithoutChangingConditions(){
        String longText="운영 전환 전에 출고 API의 작업 절차와 현업 확인 사항을 다시 확인하기로 논의함. 적용 범위는 별도 승인 후 결정할 예정임 〔자료 5〕";
        String compact=ReportSynthesis.shorten(longText);
        check(compact.length()<longText.length()&&compact.contains("논의")&&compact.contains("별도 승인 후 결정 예정")&&compact.contains("자료 5"));
        String unknown="일부 출고 API 검증 실패 및 12건 미완료 〔자료 1〕";
        check(ReportSynthesis.shorten(unknown).equals(unknown));
        check(ReportSynthesis.shorten("이번 실무 회의에서 현장 작업자에게 전달하기 위해 미리 준비한 일부 입고 안내서 배포 완료 〔자료 2〕").contains("일부"));
    }
    @Test void meetingFinalSummaryKeepsDecisionUncertainty(){
        var d=LocalDate.now();
        var n=List.of(src("## 논의 내용\n배포 일정 미확정\n담당자 배정 검토 예정"));
        var f=extract(Kind.MEETING,n);
        var result=summarize(Kind.MEETING,n,f,new Answer(List.of(new Highlight(List.of(1),"KEEP")),List.of()),null);
        String md=ReportTemplateLayout.format(Kind.MEETING,n,result.markdown(),"검증","작성자",d,d,d);
        check(md.contains("배포 일정은 미확정 상태입니다.")&&md.contains("## 결정 사항\n\n미기재")&&!md.contains("AI 리스크 분석 결과"));
    }
    @Test void meetingAgendaGroupsOnlyExplicitMatchesAndRetainsUnassignedDecisions(){
        var d=LocalDate.now();
        var notes=List.of(src("## 안건\n- 거래처 연동\n- 발주서 등록\n## 논의 내용\n- 거래처 연동 코드 검토\n- 발주서 등록 화면 검토\n## 결정 사항\n- 거래처 연동 시범 적용 확정\n- 승인 일정 미확정\n## 후속 조치\n- 발주서 등록 재검증 예정"));
        var facts=extract(Kind.MEETING,notes);
        var result=summarize(Kind.MEETING,notes,facts,null,null);
        String md=ReportTemplateLayout.format(Kind.MEETING,notes,result.markdown(),"검증","작성자",d,d,d);
        check(md.contains("안건 · 거래처 연동")&&md.contains("안건 · 발주서 등록"));
        check(md.contains("- 승인 일정 미확정")&&md.contains("## 결정 사항"));
        check(md.contains("**주요 안건**")&&md.contains("- 발주서 등록 재검증 예정"));
        check(extract(Kind.MEETING,List.of(src(md))).stream().noneMatch(f->f.text().startsWith("안건 · ")));
    }
    @Test void storedRiskOpinionIsDisplayedAsBulletsWithoutChangingOriginal(){
        String source=ReportRiskAppendix.CONCLUSION+"\n\n**AI 분석 의견 (LLM)**\n\n위험 점수는 57.5점입니다. 종료 지연은 변하지 않습니다.\n\n**판단 근거**\n\n지원 조건을 확인해야 합니다.";
        String packed=ReportRiskAppendix.pack(source);
        String body=ReportRiskAppendix.attach("## 참조 자료\n- 자료 1",packed);
        check(body.contains("#### AI 분석 의견 (LLM)")&&body.contains("- 위험 점수는 57.5점입니다.\n- 종료 지연은 변하지 않습니다."));
        check(body.contains("#### 판단 근거\n\n- 지원 조건을 확인해야 합니다."));
        check(ReportRiskAppendix.unpack(packed).equals(source));
        check(ReportHtml.render("검증",body,"WEEKLY_REPORT").contains("<h4>판단 근거</h4>"));
    }
    @Test void meetingConsolidatesExactAgendaDuplicatesAndActionMetadata(){
        var day=LocalDate.now();
        var n=List.of(src("## 안건\n- 거래처 연동\n## 논의 내용\n- 수신처 코드 중복 3건 확인\n- 거래처 연동 · 수신처 코드 중복 3건 확인\n## 후속 조치\n- 거래처 연동 · 샘플 전문 재전송 예정"),
            new Source(2,day,"## 후속 조치\n- 샘플 전문 재전송 예정, 담당: 현업 담당, 기한: 2026-12-23\n## 결정 사항\n- 시범 창고에서만 적용하기로 확정",false,"공유"));
        var f=extract(Kind.MEETING,n);
        String md=ReportTemplateLayout.format(Kind.MEETING,n,summarize(Kind.MEETING,n,f,null,null).markdown(),"검증","작성자",day,day,day);
        String detail=md.substring(md.indexOf("## 안건별 논의 및 후속 조치"));
        check(detail.lines().filter(l->l.contains("수신처 코드 중복 3건 확인")).count()==1);
        check(detail.lines().filter(l->l.contains("샘플 전문 재전송 예정")).count()==1);
        check(detail.contains("자료 1, 자료 2")&&detail.contains("현업 담당 〔자료 2〕")&&detail.contains("2026-12-23 〔자료 2〕"));
        check(detail.contains("## 결정 사항 (연결 안건 미확인)"));
        var again=extract(Kind.MEETING,List.of(src(md)));
        check(again.stream().anyMatch(x->x.section().equals("결정 사항")&&x.text().contains("시범 창고")));
        check(again.stream().anyMatch(x->x.section().equals("후속 조치")&&x.text().contains("현업 담당")&&x.text().contains("2026-12-23")));
    }
    @Test void meetingDoesNotMergeConflictingOwnersOrUnrelatedAgenda(){
        var day=LocalDate.now();
        var n=List.of(src("## 안건\n- 거래처 연동\n- 발주서 등록\n## 후속 조치\n- 거래처 연동 · 재검증 예정, 담당: A\n- 거래처 연동 · 재검증 예정, 담당: B\n- 발주서 등록 · 재검증 예정\n- 재검증 예정"));
        var f=extract(Kind.MEETING,n);
        String md=ReportTemplateLayout.format(Kind.MEETING,n,summarize(Kind.MEETING,n,f,null,null).markdown(),"검증","작성자",day,day,day);
        check(md.contains("담당")&&md.contains("| A")&&md.contains("| B"));
        check(md.contains("## 후속 조치 (연결 안건 미확인)"));
    }
    @Test void nestedGroupsMaintainEvidenceWhenReused(){
        String body="## 이번 주 실적\n\n- 입고 안내서 배포 완료 〔자료 1〕\n- 출고 안내서 배포 완료 〔자료 2〕\n\n## 참조 자료\n- 자료 1\n- 자료 2";
        String md=ReportReadability.organize(body);
        check(md.contains("- **안내서 배포 완료:**\n  - 입고 〔자료 1〕\n  - 출고 〔자료 2〕"));
        var f=extract(Kind.WEEKLY,List.of(src(md)));
        check(f.size()==2&&f.stream().allMatch(x->x.text().endsWith("안내서 배포 완료")));
        check(ReportHtml.render("검증",md,"WEEKLY_REPORT").contains("<strong>안내서 배포 완료:</strong><ul><li>"));
    }
}
