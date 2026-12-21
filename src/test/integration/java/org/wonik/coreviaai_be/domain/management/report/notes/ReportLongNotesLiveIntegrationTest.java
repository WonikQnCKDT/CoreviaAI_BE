package org.wonik.coreviaai_be.domain.management.report.notes;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import static org.junit.jupiter.api.Assertions.*;
import static org.wonik.coreviaai_be.domain.management.report.notes.ReportEvidence.*;

@SpringBootTest(properties={"spring.ai.openai.base-url=${AI_LLM_BASE_URL}",
    "spring.ai.openai.api-key=${AI_LLM_API_KEY}","spring.ai.openai.chat.options.model=${AI_LLM_MODEL}"})
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named="SCRUM154_LONG_LIVE",matches="true")
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
class ReportLongNotesLiveIntegrationTest {
    @Autowired ReportRanker ranker;
    record Sample(Kind kind,String prose,String table,List<String> expected,String topic) {}

    static List<Sample> examples(){
        return List.of(
            new Sample(Kind.MEETING,"""
                ## 논의 내용
                - 물류센터 야간조와 주간조가 서로 다른 문서를 보면서 동일한 송장을 여러 번 출력하는 경우가 있어 출고대에서 실제 작업 순서를 따라가며 어떤 단계에서 같은 라벨이 다시 인쇄되는지 화면별로 살펴본 뒤 중복 송장 출력 원인 조사 완료
                - 출고 승인 버튼을 누르는 직원과 실제 상자를 포장하는 직원 사이에 안내가 엇갈리는 상황을 줄이기 위해 출고대 옆에 둘 안내문과 단말기에 띄울 문구를 대조하고 현장 작업자가 쓰는 용어에 맞추어 출고 안내 문구 정리 완료
                - 전체 창고 전환 일정 미확정
                ""","""
                ## 회의록
                | 일시 | 장소 | 진행 | 기록 |
                | --- | --- | --- | --- |
                | 2026-12-18 | 본관 | 이현 | 김윤 |
                **참석자:** 이현, 김윤
                ### 안건
                1. 송장 재출력 기준
                ### 결정 사항
                - 시범 창고만 우선 적용
                ### 할 일
                | 할 일 | 담당 | 기한 |
                | --- | --- | --- |
                | 재출력 권한 점검 | 이현 | 2026-12-22 |
                ### 다음 회의
                - 일시: 2026-12-23
                - 안건: 시범 적용 결과
                """,List.of("시범 창고만 우선 적용","전체 창고 전환 일정 미확정","| 이현 | 2026-12-22 |","시범 적용 결과","출고 안내"),"송장"),
            new Sample(Kind.WEEKLY,"""
                ## 이번 주 실적
                - 현장 직원이 출고 확정 직전에 취소한 주문을 목록에서 다시 찾을 때 이전 화면에서 선택한 조건이 사라지는 불편이 있어 실제 물류센터가 사용하는 거래처와 창고 조합으로 화면을 반복해서 열어 보고 출고 검색 조건 저장 기능 개선 완료
                - 야간 작업을 마치고 인수인계를 할 때 서로 다른 양식에 적힌 수량을 일일이 옮겨 적어야 하는 부담을 덜기 위해 창고별 작업 내역과 운송사별 송장 내역을 같은 순서로 나열하고 교대 인수인계 서식 정리 완료
                - 출고 API 70%
                ## 이슈
                - QA 담당자 차주 필요 공수 7MD, 가용 공수 5MD
                ## 다음 주 계획
                - 검증 업무 재배분 검토 예정
                ""","""
                ## 주간 보고 (2026-12-18)
                ### 이번 주 실적
                | 업무 | 진척률 | 상태 | 비고 |
                | --- | --- | --- | --- |
                | 출고 API | 85% | 진행 중 | 기준 확인 |
                ### 다음 주 계획
                | 업무 | 목표 | 기한 |
                | --- | --- | --- |
                | 단말기 검증 | 출고 취소 확인 | 2026-12-23 |
                ### 이슈·리스크
                | 내용 | 영향 | 대응 |
                | --- | --- | --- |
                | 인증서 대기 | 검증 지연 가능 | 임시 환경 검토 |
                ### 도움 필요
                - 야간 검증 인력 지원
                """,List.of("70%","85%","2MD 부족","수치가 달라","2026-12-23","야간 검증 인력 지원","인수인계"),"검색"),
            new Sample(Kind.PROGRESS,"""
                ## 누적 실적
                - 부서 이동이 잦은 협력사 직원이 이전 창고의 재고를 계속 볼 수 있는지 확인하기 위해 인사 자료와 창고별 권한 표를 나란히 놓고 변동 이력이 있는 계정의 접근 범위를 다시 살펴본 뒤 창고 접근 권한 대조 완료
                - 담당자가 휴가 중일 때 다른 직원이 권한을 대신 승인하는 과정에서 누가 어떤 근거로 처리했는지 남길 수 있도록 운영팀과 실제 신청 양식을 함께 살펴보고 화면에 노출되는 대리 승인 이력 항목 정리 완료
                ## 이슈
                - 협력사 전환 보류
                ""","""
                ## 진행 보고
                | 프로젝트명 | 보고 기간 | 작성자 |
                | --- | --- | --- |
                | 물류 운영 | 2026-12-14 ~ 2026-12-18 | 이현 |
                ### 누적 실적
                | 업무 | 진척률 | 상태 | 비고 |
                | --- | --- | --- | --- |
                | 권한 회수 배치 | 82.5% | 진행 중 | 야간 검증 |
                ### 향후 계획
                | 업무 | 목표 | 기한 |
                | --- | --- | --- |
                | 권한 테스트 | 회수 확인 | 2026-12-16 |
                ### 이슈·리스크
                | 내용 | 영향 | 대응 |
                | --- | --- | --- |
                | 예외 규칙 미확정 | 적용 범위 변경 가능 | 현업 협의 |
                """,List.of("82.5%","기한 경과","협력사 전환 보류","예외 규칙 미확정","2026-12-16","대리 승인"),"권한"));
    }

    private static void put(ZipOutputStream zip,String path,String data)throws Exception{
        zip.putNextEntry(new ZipEntry(path));
        zip.write(data.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    @Test void longAndStructuredNotes() throws Exception {
        var day=LocalDate.of(2026,12,18);
        var dir=Files.createDirectories(Path.of("build","reports"));
        var log=new StringBuilder("kind,run,ms,ranked,rewritten,sourceCoverage,risk,requiredFields,shortened,pass\n");
        int passed=0;
        try(var zip=new ZipOutputStream(Files.newOutputStream(dir.resolve("SCRUM154-long-9.zip")))){
            for(var sample:examples()){
                var kind=sample.kind();
                String folder=kind.name()+"/";
                var notes=List.of(new Source(1,day.minusDays(1),sample.prose(),true,"비공개원제"),
                    new Source(2,day,sample.table(),false,"현장 공유"));
                var risk=kind==Kind.MEETING?null:new PeriodRisk(day.minusDays(4),day,List.of(
                    new PeriodRisk.Day(day,1,0,0,1L,1,0,0,2)),true);
                var facts=extract(kind,notes);
                put(zip,folder+"input.md",sample.prose()+"\n"+sample.table()+"\n"+(risk==null?"":risk.detail()));
                for(int i=1;i<=3;i++){
                    long start=System.nanoTime();
                    var r=ranker.summarize(kind,notes,facts,risk,26000);
                    var md=ReportTemplateLayout.format(kind,notes,r.markdown(),"물류 운영","김윤",day.minusDays(4),day,day);
                    long ms=(System.nanoTime()-start)/1_000_000;
                    var prefix=folder+"run-"+i;
                    put(zip,prefix+".md",md);
                    put(zip,prefix+".html",ReportHtml.render(kind.name(),md,ReportNotes.tag(kind).name()));
                    var used=r.evidenceIds().stream().map(id->facts.get(id-1).source()).distinct().count();
                    boolean linked=risk==null?!md.contains("AI 리스크 분석 결과"):r.combined()&&md.contains(risk.detail());
                    boolean fields=sample.expected().stream().allMatch(md::contains)&&!md.contains("비공개원제")&&!md.contains("77.5%");
                    var paragraphs=facts.stream().filter(f->f.source()==1&&f.text().length()>70).toList();
                    long shortened=paragraphs.stream().filter(f->!md.contains(f.text())&&r.evidenceIds().contains(f.id())).count();
                    boolean ok=r.ranked()&&r.rewritten()>0&&used==2&&fields&&linked&&shortened>0&&md.contains(sample.topic())&&ms<=30000;
                    if(ok)passed++;
                    log.append(kind+","+i+","+ms+","+r.ranked()+","+r.rewritten()+","+used+","+linked+","+fields+","+shortened+","+ok+"\n");
                    put(zip,prefix+"-evidence.txt",r.reason()+"\n"+facts+"\naccepted="+r.evidenceIds()+"\n"+r.markdown());
                }
            }
            put(zip,"summary.csv",log.toString());
        }
        assertEquals(9,passed,log.toString());
    }
}
