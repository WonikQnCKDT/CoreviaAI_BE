package org.wonik.coreviaai_be.domain.management.report.notes;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"spring.ai.openai.base-url=${AI_LLM_BASE_URL}",
    "spring.ai.openai.api-key=${AI_LLM_API_KEY}","spring.ai.openai.chat.options.model=${AI_LLM_MODEL}"})
@org.springframework.test.context.event.RecordApplicationEvents
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named="V14_NOTES_LIVE",matches="true")
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
class ReportRankingLiveIntegrationTest extends ReportRiskFixture {
    @Autowired org.springframework.test.context.event.ApplicationEvents events;
    @Autowired org.wonik.coreviaai_be.domain.feature.note.service.NoteService notes;
    @Autowired ReportArchiveService archive;


    @Test void verifyGroundingAndRepeatability() throws Exception {
        String mode=System.getenv("NOTE_REPORT_RISK_BATCH");
        if("30".equals(mode)||"60".equals(mode)){runRisk30(Integer.parseInt(mode));return;}
        var batch=prepareCases(notes);
        long project=batch.project();
        var cookie=loginAs(creator);
        int passed=0,attempted=0,combinedCount=0;
        StringBuilder log=new StringBuilder();
        var directory=java.nio.file.Path.of("build","reports");
        java.nio.file.Files.createDirectories(directory);
        try(var zip=new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(directory.resolve("SCRUM154-final-notes-21.zip")))){
            scenarios: for(int index:List.of(3,5,7,1,2,4,6)){
                var selected=batch.selections().get(index-1);
                var c=selected.scenario();
                String path="S"+index+"-"+c.kind().name()+"/";
                write(zip,path+"input.md",selected.input());
                var payload=new LinkedHashMap<>(body("kind",c.kind().name(),"noteIds",selected.ids()));
                if(selected.week()!=null)payload.put("week",selected.week().toString());
                for(int j=1;j<=3;j++){
                    events.clear();
                    long start=System.nanoTime();
                    var data=readResponse(postJson(PROJECTS+"/"+project+"/note-reports/drafts",cookie,
                        payload));
                    long ms=(System.nanoTime()-start)/1_000_000;
                    String draft=text(data.get("body"));
                    boolean ok=data.get("ranked").asBoolean() && ms<=30000 && !draft.contains("제외표식")&&draft.contains("작성자의 개인 노트")
                        && !draft.contains("## 서버 집계") && (index!=5||draft.contains("5MD"))
                        && (index!=6||draft.contains("85%"));
                    var ev=events.stream(ReportRanker.Evaluation.class).findFirst().orElseThrow();
                    String overview=java.util.Arrays.stream(draft.split("(?m)^## ")).filter(x->x.startsWith("이번 주 요약\n")||x.startsWith("누적 진행 현황\n")).findFirst().orElse("");
                    boolean quality=switch(index){
                        case 1 -> draft.contains("검수 범위 확정")&&draft.contains("QA 점검 예정")&&draft.contains("배포일")&&draft.contains("출고 검증");
                        case 2 -> draft.contains("미확정")&&draft.contains("거래처 연동")&&draft.contains("## 결정 사항\n\n미기재");
                        case 3 -> draft.contains("60%")&&draft.contains("인증서")&&draft.contains("대기")&&draft.contains("재연동")&&draft.contains("예정");
                        case 4 -> draft.contains("권한 설계")&&draft.contains("자료 1, 자료 3")&&draft.contains("완료")&&draft.contains("테스트");
                        case 5 -> overview.contains("필요 공수 7MD, 가용 공수 5MD")&&draft.contains("30%")&&draft.contains("재배분");
                        case 6 -> draft.contains("70% 〔자료 1〕")&&draft.contains("85% 〔자료 3〕")&&draft.contains("수치가 달라")&&!draft.contains("77.5%");
                        case 7 -> draft.contains("현업 검증")&&ev.rewritten()>0&&draft.lines().map(l->l.split("〔",2)[0].strip()).anyMatch(l->l.contains("교육")&&l.contains("배포")&&l.contains("완료")&&l.length()<=30)&&!draft.contains("이번 주에 창고 현장 교육을 위해 미리 준비해 둔 창고 교육 자료 배포 완료")&&draft.contains("문서 정리")&&draft.contains("완료")&&draft.contains("예정");
                        default -> false;
                    };
                    boolean linked=index<=2?
                        !ev.riskInput()&&!ev.combined()&&!draft.contains("AI 리스크 분석 결과"):
                        ev.riskInput()&&ev.combined()&&draft.contains("리스크 요약 · ")
                        &&draft.contains("지연 발생 1건")&&draft.contains("과부하 위험 1명")
                        &&draft.contains("종료일 영향 1건")&&draft.contains("프로젝트 예상 지연 "+(selected.week()==null?2:3)+"일")
                        &&!draft.contains("19일")&&!ReportRiskAppendix.without(draft).contains("테스트 전용 비공개 업무명");
                    var used=ev.sources();
                    boolean mixed=used.stream().anyMatch(id->id<=2)&&used.stream().anyMatch(id->id>2);
                    if(index==2)quality=quality&&used.contains(2);
                    if(index==5)quality=quality&&used.contains(2);
                    ok=ok&&quality&&linked&&mixed;
                    log.append(path).append(j).append(" mixed=").append(mixed).append(" pass=").append(ok).append(" ms=").append(ms)
                        .append(" ranked=").append(data.get("ranked").asBoolean()).append(" linked=").append(linked).append(" quality=").append(quality)
                        .append(" ").append(ev).append("\n");
                    attempted++;
                    if(ev.combined())combinedCount++;
                    if(ok)passed++;
                    write(zip,path+"run-"+j+".md","pass="+ok+" ms="+ms+"\n\n"+draft);
                    write(zip,path+"run-"+j+".html",ReportHtml.render(c.title(),draft,ReportNotes.tag(c.kind()).name()));
                    if(attempted==3&&combinedCount==0){
                        log.append("STOP: first three progress drafts had no validated risk link.\n");
                        break scenarios;
                    }
                }
            }
            write(zip,"summary.txt","passed="+passed+"/"+attempted+" planned=21\n"+log);
        }
        assertEquals(21,passed);
    }
    @Test @EnabledIfEnvironmentVariable(named="SCRUM154_THREE_LIVE",matches="true")
    void verifyThreeFinalReportsOnly() throws Exception {
        // One real HTTP draft per type. Existing risk snapshots are fixtures;
        // no risk-analysis or risk-LLM endpoint is invoked.
        var batch=prepareCases(notes);
        var cookie=loginAs(creator);
        var folder=java.nio.file.Path.of("build","reports");
        java.nio.file.Files.createDirectories(folder);
        int passed=0;
        StringBuilder log=new StringBuilder();
        try(var zip=new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(folder.resolve("SCRUM154-final-three-reports.zip")))){
            for(int index:List.of(5,3,2)){
                var selected=batch.selections().get(index-1);
                var c=selected.scenario();
                String path=c.kind().name()+"/";
                write(zip,path+"input.md",selected.input());
                var payload=new LinkedHashMap<>(body("kind",c.kind().name(),"noteIds",selected.ids()));
                if(selected.week()!=null)payload.put("week",selected.week().toString());
                events.clear();
                long start=System.nanoTime();
                var data=readResponse(postJson(PROJECTS+"/"+batch.project()+"/note-reports/drafts",cookie,payload));
                long ms=(System.nanoTime()-start)/1_000_000;
                String md=text(data.get("body"));
                var ev=events.stream(ReportRanker.Evaluation.class).findFirst().orElseThrow();
                boolean meeting=c.kind()==ReportEvidence.Kind.MEETING;
                boolean ok=data.get("ranked").asBoolean()&&ms<=30000&&!md.contains("제외표식")
                    &&(meeting?!ev.riskInput()&&!md.contains("AI 리스크 분석 결과")&&md.contains("미확정")&&md.contains("## 결정 사항\n\n미기재")
                        :ev.combined()&&md.contains("리스크 요약 · ")&&md.contains(ReportRiskAppendix.HEADING)
                            &&md.contains("프로젝트 예상 지연 "+(selected.week()==null?2:3)+"일"));
                if(ok)passed++;
                log.append(path).append(" pass=").append(ok).append(" ms=").append(ms).append(" ").append(ev).append("\n");
                write(zip,path+"output.md",md);
                write(zip,path+"output.html",ReportHtml.render(c.title(),md,ReportNotes.tag(c.kind()).name()));
            }
            write(zip,"summary.txt","passed="+passed+"/3\n"+log);
        }
        assertEquals(3,passed);
    }

    @Test @EnabledIfEnvironmentVariable(named="SCRUM154_BULK_LIVE",matches="true")
    void verifyBulkThreeReportsOnly() throws Exception {
        var batch=prepareCases(notes,bulkScenarios());
        var cookie=loginAs(creator);
        var folder=java.nio.file.Files.createDirectories(java.nio.file.Path.of("build","reports"));
        int attempted=0,passed=0;
        var log=new StringBuilder();
        try(var zip=new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(folder.resolve("SCRUM154-bulk-three.zip")))){
            for(var selected:batch.selections()){
                var c=selected.scenario();
                String prefix=c.kind().name()+"/";
                write(zip,prefix+"input.md",selected.input());
                var input=reportInputs.load(creator.getId(),batch.project(),c.kind(),selected.week(),selected.ids());
                var facts=ReportEvidence.extract(c.kind(),input.notes());
                int chars=facts.stream().mapToInt(f->f.text().length()).sum();
                assertTrue(chars>=4500&&chars<=16000&&facts.size()<=300);
                if(c.kind()!=ReportEvidence.Kind.MEETING){
                    var risk=reportInputs.risk(creator.getId(),batch.project(),c.kind(),input.period());
                    var day=risk.days().get(risk.days().size()-1).date();
                    var prediction=org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod.defaultFor(day);
                    var pdf=new java.io.ByteArrayOutputStream();
                    try(var doc=new org.apache.pdfbox.pdmodel.PDDocument()){
                        doc.addPage(new org.apache.pdfbox.pdmodel.PDPage());doc.save(pdf);
                    }
                    // Archive-only test fixture. Never run risk simulation/LLM to render a note report.
                    archive.storePdf(creator.getId(),batch.project(),100000L+risk.latestSnapshotId(),day,
                        prediction.startDate(),prediction.endDate(),"테스트 전용 저장 수동 분석",pdf.toByteArray(),
                        "### 결론 — 종합 판단 및 후속 조치\n\n**AI 분석 의견 (LLM · 저장 형식 검증용 모의 데이터)**\n\n"
                        +"테스트용 저장 분석 의견입니다. 공식 자동 분석의 판정 및 수치는 위 상세 결과에서 확인해 주세요.\n\n"
                        +"**판단 근거**\n\n실제 대응의 효과는 검증된 시뮬레이션 결과로 판단해야 합니다.\n\n"
                        +"**3. PM 후속 조치**\n\n가용 공수를 확인해 주세요. 대응 방안의 적용 여부를 검토해 주세요.");
                }
                var payload=new LinkedHashMap<>(body("kind",c.kind().name(),"noteIds",selected.ids()));
                if(selected.week()!=null)payload.put("week",selected.week().toString());
                events.clear();
                attempted++;
                long start=System.nanoTime();
                var data=readResponse(postJson(PROJECTS+"/"+batch.project()+"/note-reports/drafts",cookie,payload));
                long ms=(System.nanoTime()-start)/1_000_000;
                String md=text(data.get("body"));
                var ev=events.stream(ReportRanker.Evaluation.class).findFirst().orElseThrow();
                boolean meeting=c.kind()==ReportEvidence.Kind.MEETING;
                boolean linked=meeting?!ev.riskInput()&&!md.contains("AI 리스크 분석 결과"):
                    ev.combined()&&md.contains(ReportRiskAppendix.HEADING)
                        &&md.contains("프로젝트 예상 지연 "+(selected.week()==null?2:3)+"일");
                boolean quality=BulkReportCases.required(c.kind(),md)
                    &&(meeting?md.contains("안건 · 거래처 연동")&&md.contains("안건 · 발주서 등록"):
                        md.contains("#### 판단 근거")&&md.contains("- 가용 공수를 확인해 주세요.\n- 대응 방안의 적용 여부를 검토해 주세요."));
                boolean origins=ev.sources().stream().anyMatch(i->i<=2)&&ev.sources().stream().anyMatch(i->i>2);
                boolean ok=data.get("ranked").asBoolean()&&quality&&linked&&origins&&ms<=30000;
                if(ok)passed++;
                log.append(prefix).append(" pass=").append(ok).append(" notes=").append(input.notes().size())
                    .append(" facts=").append(facts.size()).append(" inputFactChars=").append(chars)
                    .append(" overviewChars=").append(BulkReportCases.overviewChars(md))
                    .append(" required=").append(quality).append(" linked=").append(linked)
                    .append(" mixedOrigins=").append(origins).append(" ms=").append(ms).append(' ').append(ev).append('\n');
                write(zip,prefix+"output.md",md);
                write(zip,prefix+"output.html",ReportHtml.render(c.title(),md,ReportNotes.tag(c.kind()).name()));
                // No additional paid request after a provider/transport failure.
                if(ev.reason().startsWith("CALL_ERROR")||ev.reason().equals("NOT_READY")||ev.reason().equals("TIMEOUT")){
                    log.append("STOP: provider call failed; remaining cases not attempted.\n");
                    break;
                }
            }
            write(zip,"summary.txt","passed="+passed+"/3 attempted="+attempted+"/3\n"+log);
        }
        assertEquals(3,passed,log.toString());
    }

    private static void write(java.util.zip.ZipOutputStream z,String path,String content)throws java.io.IOException{
        z.putNextEntry(new java.util.zip.ZipEntry(path));
        z.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        z.closeEntry();
    }
    @Autowired ReportRanker batchRanker;
    record RiskCase(String code,String name,String topic,String review,int score,PeriodRisk.Day day){}
    static List<RiskCase> riskCases(){
        var base=java.time.LocalDate.of(2026,12,9);
        return List.of(
            new RiskCase("P01","구매 발주 시스템 개선","발주서 중복 등록","납기 변경 승인",0,new PeriodRisk.Day(base,0,0,0,0L,0,0,0,0)),
            new RiskCase("P02","전자 결재","대결자 지정","결재선 변경",0,new PeriodRisk.Day(base,0,0,0,0L,0,0,0,0)),
            new RiskCase("P03","출입 게이트","방문증 인식","퇴실 기록 누락",0,new PeriodRisk.Day(base,0,0,0,0L,0,0,0,0)),
            new RiskCase("P04","품질 문서 이관","검사성적서 이관","문서 개정 이력",4,new PeriodRisk.Day(base,1,0,0,0L,0,0,0,0)),
            new RiskCase("P05","계약 원본 보존","전자서명 검증","보존 연한 산정",4,new PeriodRisk.Day(base,1,0,0,0L,0,0,0,0)),
            new RiskCase("P06","감사 증빙","증빙 첨부","감사 대상 분류",10,new PeriodRisk.Day(base,1,0,0,1L,0,0,0,0)),
            new RiskCase("P07","재고 동기화","재고 수량 동기화","입출고 취소",4,new PeriodRisk.Day(base,0,1,0,0L,0,0,1,0)),
            new RiskCase("P08","사내 업무포털 고도화","통합 검색","부서별 접근 권한",40,new PeriodRisk.Day(base,1,1,1,1L,4,0,0,1)),
            new RiskCase("P09","배차 최적화","배차 순서 산정","긴급 배송 배정",47,new PeriodRisk.Day(base,0,1,0,1L,5,0,0,3)),
            new RiskCase("P10","생산 실적 집계","설비별 실적 집계","교대조 구분",19,new PeriodRisk.Day(base,0,1,0,1L,1,0,0,1)),
            new RiskCase("P11","모바일 검수","검수 사진 업로드","오프라인 재전송",45,new PeriodRisk.Day(base,0,1,0,1L,4,0,0,3)),
            new RiskCase("P12","발주 승인","발주 단가 승인","금액별 전결 기준",12,new PeriodRisk.Day(base,0,1,0,1L,0,0,0,0)),
            new RiskCase("P13","창고 피킹","피킹 동선 조회","부분 출고",5,new PeriodRisk.Day(base,0,0,0,1L,0,0,0,0)),
            new RiskCase("P14","협력사 포털","협력사 등록","계정 만료",0,new PeriodRisk.Day(base,0,0,0,0L,0,0,0,0)),
            new RiskCase("P15","원가 배부","공통비 배부","원가 센터 매핑",7,new PeriodRisk.Day(base,0,0,0,1L,0,0,0,0)),
            new RiskCase("P16","설비 알람","설비 이상 감지","알림 중복 발송",38,new PeriodRisk.Day(base,0,1,0,1L,4,0,0,2)),
            new RiskCase("P17","검사 장비 연동","검사값 수집","장비별 단위 변환",40,new PeriodRisk.Day(base,0,2,0,1L,4,0,0,2)),
            new RiskCase("P18","라벨 인쇄","라벨 재출력","바코드 인식",27,new PeriodRisk.Day(base,0,1,0,0L,4,0,0,1)),
            new RiskCase("P19","출하 검증","출하 수량 검증","송장 취소",26,new PeriodRisk.Day(base,0,1,0,0L,4,0,0,1)),
            new RiskCase("P20","설계 승인","도면 개정 승인","변경 이력 조회",9,new PeriodRisk.Day(base,0,1,0,0L,0,1,0,0)),
            new RiskCase("P21","정산 마감","정산 금액 대조","마감 후 취소",19,new PeriodRisk.Day(base,0,1,0,0L,4,0,0,1)),
            new RiskCase("P22","생산 설비 모니터링 고도화","진동 센서 수집","경보 임계값 설정",60,new PeriodRisk.Day(base,1,3,0,2L,5,0,0,2)),
            new RiskCase("P23","물류 관제","차량 위치 표시","도착 시간 계산",61,new PeriodRisk.Day(base,0,3,0,1L,5,0,0,5)),
            new RiskCase("P24","고객 보상","보상 신청 접수","금액 상한 설정",36,new PeriodRisk.Day(base,1,1,0,1L,1,0,0,2)),
            new RiskCase("P25","보안 로그","접근 로그 수집","보관 기간 설정",76,new PeriodRisk.Day(base,0,4,0,4L,6,0,0,6)),
            new RiskCase("P26","공정 추적","공정 이력 조회","재작업 경로 추적",57,new PeriodRisk.Day(base,0,2,0,2L,4,0,0,5)),
            new RiskCase("P27","재해 복구","백업 복구 절차","서비스 전환 순서",82,new PeriodRisk.Day(base,0,6,0,4L,6,0,0,8)),
            new RiskCase("P28","정밀 계측","계측값 보정","소수점 처리",0,new PeriodRisk.Day(base,0,0,0,0L,0,0,0,0)),
            new RiskCase("P29","정밀 계측 추가 변경","추가 계측 범위","보정값 재계산",17,new PeriodRisk.Day(base,0,1,0,1L,1,0,0,1)),
            new RiskCase("P30","부품 추적","부품 로트 조회","대체 부품 등록",1,new PeriodRisk.Day(base,0,0,1,0L,0,0,0,0))
        );
    }

    static List<ReportEvidence.Source> mockNotes(RiskCase c,ReportEvidence.Kind kind){
        var base=c.day().date();
        boolean weekly=kind==ReportEvidence.Kind.WEEKLY;
        String done=weekly?"## 금주 실적\n":"## 주요 수행 실적\n";
        String next=weekly?"## 차주 계획\n":"## 향후 추진 계획\n";
        String issue="## 이슈\n";
        int n=Integer.parseInt(c.code().substring(1));
        String check=c.day().overload()>0?"검증 인력 배정 검토 요청":"검증 자료 공유 요청";
        String issueNote=switch(n%5){
            case 0 -> c.topic()+" 검증 환경 접근 승인 대기";
            case 1 -> c.review()+" 변경 요청 2건 검토 중";
            case 2 -> c.topic()+" 예외 처리 기준 미확정";
            case 3 -> c.topic()+" 시범 적용 범위 협의 중";
            default -> c.review()+" 추가 검증 필요";
        };
        String action=switch(n%4){
            case 0 -> "회귀 테스트 예정";
            case 1 -> "사용자 교육 예정";
            case 2 -> "운영 전환 검토 예정";
            default -> "현업 시연 예정";
        };
        var bodies=List.of(done+c.topic()+" 점검표 작성 완료",
            issue+c.review()+" 일정 미확정",
            done+c.topic()+" 테스트 "+(n+6)+"건 수행",
            done+"이번 실무 회의에서 현장 작업자에게 전달하기 위해 미리 준비한 "+c.topic()+" 안내서 배포 완료",
            issue+issueNote+"\n"+check,
            next+c.review()+" 재검증 예정",
            done+c.topic()+" 점검표 작성 완료",
            next+c.topic()+" "+action);
        List<ReportEvidence.Source> notes=new ArrayList<>();
        for(int i=0;i<bodies.size();i++){
            long id=n*100L+i+1;
            var date=weekly?base.minusDays(2).plusDays(i*6L/7):base.minusDays(8-i*8L/7);
            notes.add(new ReportEvidence.Source(id,date,bodies.get(i),i<2,
                i<2?"비공개 제목":c.code()+" "+c.name()+(i%2==0?" 개발":" 현업")+" "+(i+1)));
        }
        return notes;
    }
    static PeriodRisk mockRisk(RiskCase c,ReportEvidence.Kind kind){
        var base=c.day().date();
        boolean weekly=kind==ReportEvidence.Kind.WEEKLY;
        return new PeriodRisk(base.minusDays(weekly?2:8),base.plusDays(weekly?4:0),List.of(c.day()),true);
    }

    @Test @EnabledIfEnvironmentVariable(named="SCRUM154_TWO_LIVE",matches="true")
    void verifyTwoCasesOnly() throws Exception {
        // Exactly one weekly (P26) and one progress (P27) request; no batch.
        runRiskCases(List.of(25,26),"SCRUM154-final-risk-two.zip");
    }

    private void runRisk30(int count) throws Exception {
        runRiskCases(java.util.stream.IntStream.range(0,count).boxed().toList(),"SCRUM154-final-risk-"+count+".zip");
    }

    private void runRiskCases(List<Integer> indices,String filename) throws Exception {
        int count=indices.size();
        var dir=java.nio.file.Path.of("build","reports");
        java.nio.file.Files.createDirectories(dir);
        int attempted=0,passed=0,errors=0;
        StringBuilder log=new StringBuilder();
        var cases=riskCases();
        try(var zip=new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(dir.resolve(filename)))){
            for(int i:indices){
                var c=cases.get(i%30);
                var kind=((i%2==0)^(i>=30))?ReportEvidence.Kind.PROGRESS:ReportEvidence.Kind.WEEKLY;
                var sources=mockNotes(c,kind);
                var risk=mockRisk(c,kind);
                var facts=ReportEvidence.extract(kind,sources);
                String path=c.code()+"-"+kind.name()+"/";
                StringBuilder input=new StringBuilder("# "+c.name()+" · "+kind+"\n\n"+
                    "모의 노트 8개 · 기존 수동 분석 1회 · 원본 점수 "+c.score()+"점(대조용)\n"+
                    "분석 기준일 2026-12-09 · 공수 예측 2026-12-10 ~ 2026-12-16\n");
                for(int j=0;j<sources.size();j++){
                    var src=sources.get(j);
                    input.append("\n### 자료 ").append(j+1).append(" · ").append(src.personal()?"개인":src.title())
                        .append(" · ").append(src.date()).append("\n").append(src.body()).append("\n");
                }
                write(zip,path+"input.md",input+"\n"+risk.detail());
                events.clear();
                long start=System.nanoTime();
                var r=batchRanker.summarize(kind,sources,facts,risk,26000);
                long ms=(System.nanoTime()-start)/1_000_000;
                var ev=events.stream(ReportRanker.Evaluation.class).findFirst().orElseThrow();
                boolean mixed=ev.sources().stream().anyMatch(x->x<=2)&&ev.sources().stream().anyMatch(x->x>2);
                String md=r.markdown();
                String overview=md.split("\n## ",2)[0];
                boolean coverage=risk.active().stream().allMatch(id->overview.contains(PeriodRisk.headline(risk.lines().get(id))));
                boolean quality=coverage&&md.contains(risk.detail())&&md.contains(c.review()+" 일정 미확정")
                    &&md.contains(c.topic()+" 점검표 작성 완료 〔자료 1, 자료 7〕")
                    &&md.contains("테스트 "+(Integer.parseInt(c.code().substring(1))+6)+"건 수행")
                    &&md.contains("재검증 예정")&&!md.contains("비공개 제목");
                boolean ok=r.ranked()&&r.combined()&&quality&&mixed&&ms<=30000;
                attempted++;
                if(ok)passed++;
                log.append(path).append(" pass=").append(ok).append(" mixed=").append(mixed)
                   .append(" quality=").append(quality).append(" ms=").append(ms).append(" ").append(ev).append("\n");
                write(zip,path+"output.md",md);
                write(zip,path+"output.html",ReportHtml.render(c.name(),md,ReportNotes.tag(kind).name()));
                errors=r.ranked()?0:errors+1;
                if(errors>=3){log.append("STOP: 3 consecutive unvalidated model outputs\n");break;}
            }
            write(zip,"summary.txt","passed="+passed+"/"+attempted+" planned="+count+"\n"+log);
        }
        assertEquals(count,passed);
    }
}
