package org.wonik.coreviaai_be.domain.management.report.notes;

import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.wonik.coreviaai_be.domain.management.report.notes.ReportEvidence.*;

class ReportTemplateLayoutTest {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    private static String draft(Kind kind,String src,boolean ai) {
        var date=LocalDate.of(2026,12,20);
        var notes=List.of(new Source(1,date,src,true,"숨긴 제목"));
        var facts=extract(kind,notes);
        var result=ai?summarize(kind,notes,facts,new Answer(
            facts.stream().map(f->new Highlight(List.of(f.id()),"KEEP")).toList(),List.of()),null)
            :render(kind,notes,facts,"");
        check(result.ranked()==ai);
        var text=ReportTemplateLayout.format(kind,notes,result.markdown(),"재고 관리","홍길동",date,date,date);
        check(text.contains("## 참조 자료")&&!text.contains("숨긴 제목"));
        check(ReportHtml.render("제목",text,"tag").contains("<table"));
        return text;
    }

    @Test void meeting() {
        var text=draft(Kind.MEETING,"""
            ## 회의록
            | 일시 | 장소 | 진행 | 기록 |
            | --- | --- | --- | --- |
            | 2026-12-20 | 본관 | 이현 | 박윤 |
            **참석자:** 이현, 박윤
            ### 안건
            1. 배포 검토
            ### 논의 내용
            - 권한 확인
            ### 결정 사항
            - 배포 보류
            ### 할 일
            | 할 일 | 담당 | 기한 |
            | --- | --- | --- |
            | 검증 | 박윤 |  |
            ### 다음 회의
            - 일시: 2026-12-23
            - 안건: 재검토
            """,true);
        check(text.contains("| 2026-12-20 | 본관 | 이현 | 박윤 |"));
        check(text.contains("**참석자:** 이현, 박윤") && text.contains("| 검증 | 박윤 | — |"));
        check(text.contains("## 핵심 요약") && text.contains("## 다음 회의\n\n- 일시: 2026-12-23"));
        check(!text.contains("AI 리스크 분석 결과"));
    }

    @Test void weekly() {
        String src="""
            ## 주간 보고 (2026-12-20)
            ### 이번 주 요약
            - 검증 진행
            ### 이번 주 실적
            | 업무 | 진척률 | 상태 | 비고 |
            | --- | --- | --- | --- |
            | 출고 | 72.5% | 진행 중 |  |
            ### 다음 주 계획
            | 업무 | 목표 | 기한 |
            | --- | --- | --- |
            | 배포 | 승인 | 2026-12-19 |
            | QA | 검증 | 2026-12-23 |
            ### 이슈·리스크
            | 내용 | 영향 | 대응 |
            | --- | --- | --- |
            | 지연 | 일정 | 재협의 |
            ### 도움 필요
            - 장비 지원
            """;
        for(boolean ai:List.of(true,false)){
            var text=draft(Kind.WEEKLY,src,ai);
            check(text.contains("| 출고 | 72.5% | 진행 중 | — |"));
            check(text.contains("| 지연 | 일정 | 재협의 |")&&text.contains("## 도움 필요\n\n- 장비 지원"));
            check(text.indexOf("| QA | 검증 |")>=0 && text.indexOf("| QA | 검증 |")<text.indexOf("**기한 경과"));
            check(text.indexOf("| 배포 | 승인 |")>text.indexOf("**기한 경과"));
        }
    }

    @Test void progress() {
        var text=draft(Kind.PROGRESS,"""
            ## 진행 보고
            | 프로젝트명 | 보고 기간 | 작성자 |
            | --- | --- | --- |
            | 잘못된 이름 | 과거 | 이전 작성자 |
            ### 누적 진행 현황
            - API 개발 중
            ### 누적 실적
            - 단위 테스트 통과
            """,true);
        check(!text.contains("이전 작성자") && text.contains("| 재고 관리 | 2026-12-20 ~ 2026-12-20 | 홍길동 |"));
        check(text.contains("## 누적 실적\n\n- 단위 테스트 통과"));
        check(text.contains("## 향후 계획") && text.contains("## 누적 실적"));
    }

    @Test void preserveConflictsAndComputeDecimalGap(){
        var md=draft(Kind.WEEKLY,"## 금주 실적\n출고 API 70%\n출고 API 85%\n목표 95%\n## 이슈\nQA 필요 공수 7.2MD, 가용 공수 5MD",false);
        check(md.contains("출고 API 수치가 달라")&&md.contains("70% / 85%")&&!md.contains("77.5%"));
        check(md.contains("2.2MD가 부족합니다")&&md.contains("| 출고 API | 70% / 85% | 수치가 달라 확인 필요 |"));
        check(md.contains("- 목표 95%")&&!md.contains("| 목표 | 95% |"));
    }
    @Test void explicitOwnerOnly(){
        var md=draft(Kind.MEETING,"## 논의 내용\n전환 보류\n## 할 일\n점검, 담당: 이현, 기한: 2026-12-25\n검증 예정",false);
        check(md.contains("| 점검 | 이현 | 2026-12-25 |")&&md.contains("- 검증 예정")&&!md.contains("| 검증 예정 | 이현 |"));
        check(md.contains("## 연결 안건 미확인 — 논의 내용\n\n- 전환 보류")&&md.contains("## 결정 사항\n\n미기재"));
    }
    @Test void negativeStatusAndCapacity(){
        var md=draft(Kind.PROGRESS,"## 누적 실적\n복구 미완료\n테스트 80% 진행 중\n## 이슈\nQA 필요 공수 4MD, 가용 공수 5MD",false);
        check(md.contains("- 복구 미완료")&&md.contains("| 테스트 | 80% | 진행 중 | — |")&&!md.contains("- 복구 완료"));
        check(!md.contains("MD 부족")&&!md.contains("MD가 부족합니다"));
    }
}
