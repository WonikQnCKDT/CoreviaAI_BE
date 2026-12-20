package org.wonik.coreviaai_be.domain.management.report.notes;

import org.junit.jupiter.api.Test;

class ReportHtmlTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    @Test void tableAndSafeInline(){
        String html=ReportHtml.render("제목 <script>","""
            ## 실적
            | 업무 | 결과 |
            | --- | :---: |
            | **API** | 80% |
            | 테스트 | A\\|B |
            - <img src=x onerror=alert(1)>
            - &lt;script&gt;
            - \\*원문\\*
            ""","PROGRESS_REPORT");
        check(html.contains("<th>업무</th>")&&html.contains("<td><strong>API</strong></td>"));
        check(html.contains("<td>A|B</td>")&&html.contains("80%"));
        check(html.contains("진행보고서")&&!html.contains("<script>")&&!html.contains("<img"));
        check(html.contains("&lt;script&gt;")&&html.contains("*원문*"));
    }
    @Test void plainParagraphAndLists(){
        String html=ReportHtml.render("주간","## 제목\n1. 첫째\n2. 둘째\n- 항목\n본문","WEEKLY_REPORT");
        check(html.contains("<ol><li>첫째</li><li>둘째</li></ol><ul><li>항목</li></ul><p>본문</p>"));
    }
}
