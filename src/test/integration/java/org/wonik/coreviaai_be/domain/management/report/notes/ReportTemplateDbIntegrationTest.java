package org.wonik.coreviaai_be.domain.management.report.notes;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class ReportTemplateDbIntegrationTest {
    @Autowired JdbcTemplate jdbc;

    @Test void seededTemplatesHaveExpectedSectionsAndTags() {
        for (String kind : new String[]{"MEETING","WEEKLY_REPORT","PROGRESS_REPORT"}) {
            String content = jdbc.queryForObject("""
                SELECT t.content FROM note_templates t
                JOIN note_template_tags x ON x.template_id=t.id AND x.tag_code=t.kind
                WHERE t.scope='SYSTEM' AND t.created_by IS NULL AND t.kind=?
                """,String.class,kind);
            assertNotNull(content);
            if (kind.equals("MEETING")) {
                assertTrue(content.contains("| 일시 | 장소 | 진행 | 기록 |") && content.contains("### 다음 회의"));
            } else {
                assertTrue(content.contains("| 업무 | 진척률 | 상태 | 비고 |") && content.contains("### 도움 필요"));
                assertTrue(content.contains(kind.equals("WEEKLY_REPORT")?"### 이번 주 실적":"### 누적 실적"));
            }
        }
    }
}
