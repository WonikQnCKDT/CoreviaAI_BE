package org.wonik.coreviaai_be.domain.management.report.notes;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.*;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.*;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.report.RiskReportData;
import static org.junit.jupiter.api.Assertions.*;

class ReportRiskMarkdownTest {
    @Test void rendersActualSnapshotFieldsWithoutModel(){
        var day=LocalDate.of(2026,12,9);
        var z=BigDecimal.ZERO;
        var one=BigDecimal.ONE;
        var score=new RiskScoreResponse(1L,26L,day,Instant.EPOCH,"V1",57,null);
        var task=new RiskTaskDetailResponse(1L,DelayJudgment.DELAY_RISK,ImpactStatus.PROJECT_END,ImpactCause.SELF_DELAY,
            10,3,7,new BigDecimal("70"),new BigDecimal("-20"),new BigDecimal("2"),new BigDecimal("4"),
            new BigDecimal("3"),one,new BigDecimal("133.33"),0,false,4,day.plusDays(6),2,1,2,1,5,1);
        var person=new PersonLoadResult(5L,new BigDecimal("7"),new BigDecimal("5"),new BigDecimal("2"),
            new BigDecimal("140"),OverloadJudge.Judgment.OVERLOAD_RISK);
        var data=new RiskReportData(1L,"공정",score,day.plusDays(1),day.plusDays(7),day.plusDays(3),day.plusDays(8),
            5,false,List.of(),List.of(new RiskReportData.TaskRow(task,"공정|이력",List.of("담당자"),day.plusDays(3))),
            List.of(new RiskReportData.PersonRow(person,"담당자")),null,List.of(),0);
        String md=ReportRiskMarkdown.render(data,day,day);
        assertTrue(md.contains("57점")&&md.contains("5영업일")&&md.contains("공정｜이력"));
        assertTrue(md.contains("7MD | 5MD | 2MD | 140%"));
        assertTrue(md.contains("70% | 50% | -20%p")); // D06 is completed MD, not progress percent.
        assertTrue(md.contains("지연 위험")&&md.contains("종료일 영향"));
        assertFalse(md.contains("검증된 대응 방안 및 예상 개선 효과"));
        assertTrue(md.contains("유형별 대응 우선순위"));
        assertTrue(ReportRiskAppendix.pack(md).startsWith(ReportRiskAppendix.PREFIX));
    }
}
